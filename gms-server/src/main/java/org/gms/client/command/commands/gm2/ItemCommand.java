/*
    This file is part of the HeavenMS MapleStory Server, commands OdinMS-based
    Copyleft (L) 2016 - 2019 RonanLana

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

/*
   @Author: Arthur L - Refactored command content into modules
*/
package org.gms.client.command.commands.gm2;

import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.command.Command;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;
import org.gms.util.I18nUtil;

import static java.util.concurrent.TimeUnit.DAYS;

@Slf4j
public class ItemCommand extends Command {
    {
        setDescription(I18nUtil.getMessage("ItemCommand.message1"));
    }

    @Override
    public void execute(Client c, String[] params) {
        Character player = c.getPlayer();

        if (params.length < 1) {
            player.yellowMessage(I18nUtil.getMessage("ItemCommand.message2"));
            return;
        }

        int itemId = Integer.parseInt(params[0]);
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        // [DIAG-ITEM] 诊断 !item 发放链路：确认每个门禁的判定结果（2026-12-17）
        log.info("[DIAG-ITEM] cmd itemId={} name={} exists={} invType={}", itemId,
                ii.getName(itemId), ii.itemExists(itemId),
                ItemConstants.getInventoryType(itemId));

        if (ii.getName(itemId) == null) {
            player.yellowMessage(I18nUtil.getMessage("ItemCommand.message3", params[0]));
            return;
        }

        short quantity = 1;
        if (params.length >= 2) {
            quantity = Short.parseShort(params[1]);
        }

        if (GameConfig.getServerBoolean("block_generate_cash_item") && ii.isCash(itemId)) {
            player.yellowMessage(I18nUtil.getMessage("ItemCommand.message4"));
            return;
        }

        if (ItemConstants.isPet(itemId)) {
            if (params.length >= 2) {   // thanks to istreety & TacoBell
                quantity = 1;
                long days = Math.max(1, Integer.parseInt(params[1]));
                long expiration = System.currentTimeMillis() + DAYS.toMillis(days);
                int petid = Pet.createPet(itemId);

                InventoryManipulator.addById(c, itemId, quantity, player.getName(), petid, expiration);
                player.dropMessage(5, I18nUtil.getMessage("ItemCommand.message7", ii.getName(itemId), days));
                return;
            } else {
                player.yellowMessage(I18nUtil.getMessage("ItemCommand.message5"));
                return;
            }
        }

        // 装备美术门禁：String 里有名字但 Character 无角色资源时，客户端会显示
        // 「有名字没图标」的坏装备（用户 2026-11-24 实拍 !item 1113028 无图标即此类）。
        // 发放前先判角色资源存在，缺失则拒绝并提示，避免生成不可穿戴/无图标装备。
        boolean isEquip = ItemConstants.getInventoryType(itemId) == InventoryType.EQUIP;
        if (isEquip && !ii.hasEquipArt(itemId)) {
            player.dropMessage(5, I18nUtil.getMessage("ItemCommand.message8", params[0]));
            return;
        }

        short flag = 0;
        if (player.gmLevel() < 3) {
            flag |= ItemConstants.ACCOUNT_SHARING;
            flag |= ItemConstants.UNTRADEABLE;
        }

        // 装备类道具每件数量恒为 1（InventoryManipulator 约束）。按 quantity 循环创建多件，
        // 否则 addByIdInternal 会以 "Trying to create equip with non-one quantity" 抛异常。
        if (isEquip) {
            for (int i = 0; i < quantity; i++) {
                if (!InventoryManipulator.addById(c, itemId, (short) 1, player.getName(), -1, flag, -1)) {
                    break;  // 背包已满，addById 内部已发送提示，避免继续循环刷屏
                }
            }
        } else {
            InventoryManipulator.addById(c, itemId, quantity, player.getName(), -1, flag, -1);
        }
        player.dropMessage(5, I18nUtil.getMessage("ItemCommand.message6", ii.getName(itemId), quantity));
    }
}
