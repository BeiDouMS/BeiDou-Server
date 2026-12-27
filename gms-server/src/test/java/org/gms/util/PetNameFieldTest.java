package org.gms.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class PetNameFieldTest {
    private static final Charset GBK = Charset.forName("GBK");
    private static final String TEMPLATE = "异世界的深棕色小猎犬";

    @Test
    void defaultNameMarkerRequiresMatchingExpansionTemplate() {
        assertArrayEquals(new byte[13], PetNameField.encode(5004045, TEMPLATE, GBK, id -> TEMPLATE));
        assertArrayEquals(new byte[13], PetNameField.encode(5004042, "고스트 주황버섯", GBK, id -> "고스트 주황버섯"));
        assertArrayEquals(new byte[13], PetNameField.encode(5002423, "欧佩龙", StandardCharsets.US_ASCII, id -> "欧佩龙"));
        assertArrayEquals(Arrays.copyOf("欧佩龙".getBytes(GBK), 13),
                PetNameField.encode(5002423, "欧佩龙", GBK, id -> "欧佩龙"));
    }

    @Test
    void customAndLegacyNamesNeverEndWithHalfACharacter() {
        byte[] six = Arrays.copyOf("异世界的深棕".getBytes(GBK), 13);
        assertArrayEquals(six, PetNameField.encode(5000000, TEMPLATE, GBK, id -> TEMPLATE));
        assertArrayEquals(six, PetNameField.encode(5004045, "异世界的深棕兔", GBK, id -> TEMPLATE));
        assertArrayEquals("A一二三四五六".getBytes(GBK),
                PetNameField.encode(5004045, "A一二三四五六", GBK, id -> TEMPLATE));
        assertArrayEquals(Arrays.copyOf("abcdef".getBytes(GBK), 13),
                PetNameField.encode(5004045, "abcdef", GBK, id -> TEMPLATE));
    }
}
