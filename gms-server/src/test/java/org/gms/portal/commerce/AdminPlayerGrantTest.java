package org.gms.portal.commerce;

import org.gms.exception.BizException;
import org.gms.model.dto.GiveResourceReqDTO;
import org.gms.service.GiveService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

/** 在任何角色查找和宠物创建之前拦截危险入参，不连接游戏世界。 */
class AdminPlayerGrantTest extends CommerceTestContext {
    @Test void petCannotReuseOneInstanceForAllRecipients() {
        var input = item(0, 5000001, 30);
        assertThrows(BizException.class, () -> new GiveService().give(input));
    }

    @Test void malformedItemQuantitiesNeverReachTheInventory() {
        var service = new GiveService();
        for (int value : new int[] {-1, 0, 32768, Integer.MAX_VALUE}) {
            assertThrows(BizException.class, () -> service.give(item(10, 5000001, value)));
            assertThrows(BizException.class, () -> service.give(item(0, 2000000, value)));
        }
    }

    private static GiveResourceReqDTO item(int target, int item, int count) {
        var input = new GiveResourceReqDTO();
        input.setWorldId(0);
        input.setPlayerId(target);
        input.setType((byte) 5);
        input.setId(item);
        input.setQuantity(count);
        return input;
    }
}
