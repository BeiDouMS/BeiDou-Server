package org.gms.server.maps;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NightMarketLifeTest {
    @Test void onlyAuditedStreetsAndTheirOwnMobFamiliesAreMapped() {
        for (int field : new int[]{740010000,740010100,740010200,740010201,740010202,740010203,740010300,740010400}) {
            for (int n = 0; n < 5; n++) assertEquals(9410000+n, NightMarketLife.localId(field, "m", 9410780+n));
            assertEquals(9410785, NightMarketLife.localId(field, "m", 9410785));
        }
        for (int field : new int[]{741010000,741010100,741010200,741010300,741020000,741020100}) {
            for (int n = 5; n < 14; n++) assertEquals(9410000+n, NightMarketLife.localId(field, "m", 9410780+n));
            assertEquals(9410794, NightMarketLife.localId(field, "m", 9410794));
        }
    }

    @Test void aquariumSpeciesAndStallUseExistingLocalReviveChains() {
        int[] species = {2230109,2230107,4230200,2230106,3230405};
        for (int field = 741000100; field <= 741000103; field++) {
            for (int i = 0; i < species.length; i++)
                assertEquals(species[i], NightMarketLife.localId(field, "m", 9410016+i));
        }
        assertEquals(9410014, NightMarketLife.localId(741020110, "m", 9410794));
    }

    @Test void unchangedForNpcUnrelatedFieldsAndExistingBossTemplates() {
        for (int id : new int[]{9410014,9410015,9410794,9410792,9410016}) {
            for (int field : new int[]{741020101,741020102,741000000,741000104,740010204,100000000})
                assertEquals(id, NightMarketLife.localId(field, "m", id));
            for (int field : new int[]{741020100,741020110,741000100})
                assertEquals(id, NightMarketLife.localId(field, "n", id));
        }
    }
}
