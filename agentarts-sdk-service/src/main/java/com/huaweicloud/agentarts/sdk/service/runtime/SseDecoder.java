package com.huaweicloud.agentarts.sdk.service.runtime;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** A decoder belongs to exactly one HTTP subscription. Split bytes before decoding UTF-8. */
final class SseDecoder {
    record Frame(String event, String id, String data) {}

    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private final List<String> data = new ArrayList<>();
    private String event = "", id;
    private boolean first = true, cr;

    List<Frame> feed(byte[] bytes) {
        List<Frame> out = new ArrayList<>();
        for (byte b : bytes) {
            if (cr && b == '\n') {
                cr = false;
                continue;
            }
            cr = b == '\r';
            if (cr || b == '\n') consume(out);
            else line.write(b);
        }
        return out;
    }

    List<Frame> finish() {
        List<Frame> out = new ArrayList<>();
        if (line.size() > 0) consume(out);
        consume(out);
        return out;
    }

    private void consume(List<Frame> out) {
        String text;
        try {
            text =
                    StandardCharsets.UTF_8
                            .newDecoder()
                            .decode(ByteBuffer.wrap(line.toByteArray()))
                            .toString();
        } catch (CharacterCodingException ex) {
            throw new IllegalStateException("Invalid UTF-8 in SSE stream");
        }
        line.reset();
        if (first && text.startsWith("\ufeff")) text = text.substring(1);
        first = false;
        if (text.isEmpty()) {
            if (!data.isEmpty())
                out.add(
                        new Frame(
                                event.isEmpty() ? "message" : event, id, String.join("\n", data)));
            event = "";
            id = null;
            data.clear();
            return;
        }
        int colon = text.indexOf(':');
        String field = colon < 0 ? text : text.substring(0, colon);
        String value = colon < 0 ? "" : text.substring(colon + 1);
        if (value.startsWith(" ")) value = value.substring(1);
        switch (field) {
            case "event" -> event = value;
            case "data" -> data.add(value);
            case "id" -> {
                if (value.indexOf('\0') < 0) id = value;
            }
            default -> {}
        }
    }
}
