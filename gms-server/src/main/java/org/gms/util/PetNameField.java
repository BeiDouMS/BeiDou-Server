package org.gms.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.function.IntFunction;

/** 083 背包宠物名固定占 13 字节，召唤和旁观包仍使用变长名称。 */
final class PetNameField {
    private static final int WIDTH = 13;
    private static final Set<Integer> EXPANSION = expansionPets();

    private PetNameField() {}

    static byte[] encode(int itemId, String name, Charset charset, IntFunction<String> templateName) {
        ByteBuffer field = ByteBuffer.allocate(WIDTH);
        if (name == null || name.isEmpty()) return field.array();
        var encoder = charset.newEncoder();
        // 仅已安装目录的原名允许留空，供客户端按模板回填。玩家改名即使同前缀也必须保留。
        if (EXPANSION.contains(itemId) && (!encoder.canEncode(name) || name.getBytes(charset).length > WIDTH)
                && name.equals(templateName.apply(itemId))) return field.array();
        // OVERFLOW 时编码器停在最后一个完整字符，剩余字节保留为 0。
        encoder.onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
                .encode(CharBuffer.wrap(name), field, true);
        return field.array();
    }

    private static Set<Integer> expansionPets() {
        var stream = PetNameField.class.getResourceAsStream("/setitem282/pet-expansion.tsv");
        if (stream == null) return Set.of();
        try (var in = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            Set<Integer> ids = new HashSet<>();
            for (String line; (line = in.readLine()) != null;) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] columns = line.split("\t", 4);
                if (columns.length < 4) return Set.of();
                for (String value : columns[2].split("[;,]")) ids.add(Integer.parseInt(value));
            }
            return Set.copyOf(ids);
        } catch (IOException | NumberFormatException ignored) {
            // 缺少可用目录时只做字符边界保护，不对任何宠物发送回填标记。
            return Set.of();
        }
    }
}
