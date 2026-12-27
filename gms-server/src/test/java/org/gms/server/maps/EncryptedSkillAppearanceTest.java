package org.gms.server.maps;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class EncryptedSkillAppearanceTest {
    private final EncryptedSkillScene scene = new EncryptedSkillScene(new int[]{11, 22, 33}, false);

    private static ByteBuffer trailer(int element) {
        var data = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x32315958).putInt(0).put((byte) 3);
        for (int id : new int[]{33, 11, 22}) data.putInt(id).put((byte) element).put((byte) 0);
        return data.flip();
    }

    @Test void reorderedElementsMatchOnlyTheirSkill() {
        scene.verifyAppearance(trailer(0), 0);
        scene.verifyAppearance(trailer(3), 1);
        assertThrows(AssertionError.class, () -> scene.verifyAppearance(trailer(3), 0));
        assertThrows(AssertionError.class, () -> scene.verifyAppearance(trailer(0), 1));
    }

    @Test void missingExtraCorruptAndRepeatedTargetsFail() {
        for (int n : new int[]{0, 26, 28}) {
            assertThrows(AssertionError.class, () -> scene.verifyAppearance(trailer(0).limit(n), 0));
        }
        for (int offset : new int[]{0, 4, 8, 9, 13, 14, 19, 20, 25, 26}) {
            assertThrows(AssertionError.class, () -> scene.verifyAppearance(trailer(0).put(offset, (byte) 99), 0));
        }
        assertThrows(AssertionError.class, () -> scene.verifyAppearance(trailer(0).putInt(15, 33), 0));
    }
}
