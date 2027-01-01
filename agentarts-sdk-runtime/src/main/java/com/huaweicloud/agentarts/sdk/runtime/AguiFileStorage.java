package com.huaweicloud.agentarts.sdk.runtime;

import static com.huaweicloud.agentarts.sdk.core.util.JsonUtils.MAPPER;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Single-process private directory. Use a separate directory per application. */
public final class AguiFileStorage implements AguiAgent.Storage {
    private final Path directory;

    // Separate handles to the same single-process directory share a claim lock.
    private static final Object[] LOCKS =
            java.util.stream.IntStream.range(0, 64).mapToObj(i -> new Object()).toArray();

    Object claimLock() {
        return LOCKS[Math.floorMod(directory.hashCode(), LOCKS.length)];
    }

    private final SecretKeySpec secret;
    private final SecureRandom random = new SecureRandom();

    public AguiFileStorage(Path path, byte[] encryptionKey) throws IOException {
        if (encryptionKey != null && encryptionKey.length != 32)
            throw new IllegalArgumentException("Expected 32 bytes");
        secret = encryptionKey == null ? null : new SecretKeySpec(encryptionKey, "AES");
        directory = path.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(directory)) throw new IOException("Invalid store directory");
        if (directory.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.createDirectories(
                    directory,
                    PosixFilePermissions.asFileAttribute(
                            PosixFilePermissions.fromString("rwx------")));
            if (!Files.getPosixFilePermissions(directory)
                    .equals(PosixFilePermissions.fromString("rwx------")))
                throw new IOException("Use a private directory with mode 0700");
        } else Files.createDirectories(directory);
    }

    private Path location(AguiAgent.Key key) throws IOException, GeneralSecurityException {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(MAPPER.writeValueAsBytes(key));
        Path target = directory.resolve(HexFormat.of().formatHex(hash) + ".run");
        if (Files.isSymbolicLink(directory) || Files.isSymbolicLink(target))
            throw new IOException("Invalid storage path");
        return target;
    }

    private byte[] convert(int mode, byte[] bytes, Path target) throws GeneralSecurityException {
        if (secret == null) return bytes;
        byte[] nonce = new byte[12];
        boolean encrypt = mode == Cipher.ENCRYPT_MODE;
        if (encrypt) random.nextBytes(nonce);
        else ByteBuffer.wrap(bytes).get(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, secret, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(
                target.getFileName().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (!encrypt) return cipher.doFinal(bytes, nonce.length, bytes.length - nonce.length);
        byte[] result = cipher.doFinal(bytes);
        return ByteBuffer.allocate(nonce.length + result.length).put(nonce).put(result).array();
    }

    @Override
    public synchronized ObjectNode read(AguiAgent.Key key) {
        try {
            Path file = location(key);
            if (Files.notExists(file)) return MAPPER.createObjectNode();
            if (Files.size(file) > 4 * 1024 * 1024 + 28) throw new IOException("Record too large");
            return (ObjectNode)
                    MAPPER.readTree(convert(Cipher.DECRYPT_MODE, Files.readAllBytes(file), file));
        } catch (Exception e) {
            throw new RuntimeProtocols.Failure(500);
        }
    }

    @Override
    public synchronized void save(AguiAgent.Key key, ObjectNode record) {
        try {
            Path target = location(key);
            byte[] value = MAPPER.writeValueAsBytes(record);
            if (value.length > 4 * 1024 * 1024) throw new RuntimeProtocols.Failure(503);
            value = convert(Cipher.ENCRYPT_MODE, value, target);
            long total = value.length;
            int count = 1;
            try (var files = Files.newDirectoryStream(directory, "*.run")) {
                for (Path file : files) {
                    if (file.equals(target)) continue;
                    if (Files.isSymbolicLink(file)) throw new IOException("Invalid record");
                    total += Files.size(file);
                    if (++count > 1024 || total > 64 * 1024 * 1024)
                        throw new RuntimeProtocols.Failure(503);
                }
            }
            Path tmp = Files.createTempFile(directory, "snapshot-", ".tmp");
            try {
                try (var channel = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                    ByteBuffer buffer = ByteBuffer.wrap(value);
                    while (buffer.hasRemaining()) channel.write(buffer);
                    channel.force(true);
                }
                Files.move(
                        tmp,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException | GeneralSecurityException e) {
            throw new RuntimeProtocols.Failure(500);
        }
    }
}
