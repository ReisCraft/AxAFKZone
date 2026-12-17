package com.artillexstudios.axafkzone.reward;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** Explicit identifiers survive config changes; legacy identifiers follow the configured payload. */
final class RewardIdentity {
    private RewardIdentity() {
    }

    static String from(Map<Object, Object> configuration) {
        Object configured = configuration.get("id");
        if (configured != null) {
            if (!(configured instanceof String id) || !id.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}") || id.startsWith("legacy-")) {
                throw new IllegalArgumentException("Reward id must be 1-128 letters, digits, dots, underscores or hyphens; legacy- is reserved");
            }
            return id;
        }
        StringBuilder payload = new StringBuilder();
        append(payload, configuration.getOrDefault("items", List.of()));
        append(payload, configuration.getOrDefault("commands", List.of()));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(payload.toString().getBytes(StandardCharsets.UTF_8));
            return "legacy-" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static void append(StringBuilder output, Object value) {
        if (value instanceof Map<?, ?> map) {
            output.append('M').append(map.size()).append(':');
            map.entrySet().stream()
                    .sorted(Comparator.comparing(entry -> String.valueOf(entry.getKey())))
                    .forEach(entry -> {
                        append(output, entry.getKey());
                        append(output, entry.getValue());
                    });
        } else if (value instanceof List<?> list) {
            output.append('L').append(list.size()).append(':');
            list.forEach(element -> append(output, element));
        } else if (value == null) {
            output.append('N');
        } else {
            String scalar = value.getClass().getName() + ":" + value;
            output.append('S').append(scalar.length()).append(':').append(scalar);
        }
    }
}
