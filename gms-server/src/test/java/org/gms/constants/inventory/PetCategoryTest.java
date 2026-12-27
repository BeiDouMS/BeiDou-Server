package org.gms.constants.inventory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PetCategoryTest {
    @Test
    void entirePetCategoryIsRecognizedWithoutAdjacentCashItems() {
        assertFalse(ItemConstants.isPet(4999999));
        for (int id = 5000000; id <= 5009999; id++) assertTrue(ItemConstants.isPet(id));
        assertFalse(ItemConstants.isPet(5010000));
        assertFalse(ItemConstants.isPet(5180000));
        assertFalse(ItemConstants.isPet(1802752));
    }
}
