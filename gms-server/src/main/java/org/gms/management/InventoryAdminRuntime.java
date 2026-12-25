package org.gms.management;

import org.gms.constants.inventory.ItemConstants;
import org.gms.net.server.Server;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.server.ItemInformationProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/** 按账号和该账号角色 ID 查游戏索引，避免遍历所有在线玩家。 */
@Component
public class InventoryAdminRuntime {
    boolean active(int owner, List<Integer> members) {
        if (members.isEmpty() || SessionCoordinator.getInstance().isAccountOnline(owner)) return true;
        return Server.getInstance().getWorlds().stream().anyMatch(world ->
                members.stream().anyMatch(id -> world.getPlayerStorage().getCharacterById(id) != null));
    }

    // 飞镖与子弹的上限由在线角色技能决定，离线维护不为其增加数量。
    int stackLimit(int itemId) {
        if (ItemConstants.isThrowingStar(itemId) || ItemConstants.isBullet(itemId)) return 0;
        return ItemInformationProvider.getInstance().getSlotMax(null, itemId);
    }

    String itemName(int id) {
        return Objects.toString(ItemInformationProvider.getInstance().getName(id), "");
    }
}
