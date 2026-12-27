/*
 * ColoringPrismHandler - 0x11D C->S handler for the full 11-tab Color Prism target space.
 *   action 0 REQUEST
 *   action 1 CONFIRM (int tintKey, int hue, int chroma, int bright, short prismPos, byte layer)
 *   action 2 CLEAR   (int tintKey, short prismPos, byte layer)
 *
 * Rules (user confirmed 2026-12-23):
 *   - Non-zero dye consumes 1 Coloring Prism (5782000).
 *   - Identity (0/0/0) / CLEAR restores for FREE (consumes no prism).
 *   - Broadcasts full character tint table via DYE_MERGE so remote players never lose prior dyes.
 *   - Always replies with RESP_RESULT (i18n) + updated DYE_LIST.
 */
package org.gms.net.server.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.net.PacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.coloring.ColoringPrismDye;
import org.gms.server.coloring.ColoringPrismPackets;
import org.gms.server.coloring.ColoringPrismStorage;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ColoringPrismHandler implements PacketHandler {
    private static final Logger log = LoggerFactory.getLogger(ColoringPrismHandler.class);

    public static final byte ACTION_REQUEST = 0;
    public static final byte ACTION_CONFIRM = 1;
    public static final byte ACTION_CLEAR = 2;

    private static final int PRISM_ITEM = 5782000;

    @Override
    public void handlePacket(InPacket p, Client c) {
        final Character player = c.getPlayer();
        if (player == null || p.available() < 1) return;
        final byte action = p.readByte();
        switch (action) {
            case ACTION_REQUEST -> player.sendPacket(ColoringPrismPackets.dyeList(player.getId()));
            case ACTION_CONFIRM -> {
                if (p.available() < 4 + 4 + 4 + 4 + 2 + 1) return;
                final int tintKey = p.readInt();
                final int hue = p.readInt();
                final int chroma = p.readInt();
                final int bright = p.readInt();
                final short prismPos = p.readShort();
                final byte layer = p.readByte();
                confirm(player, c, tintKey, hue, chroma, bright, prismPos, layer);
            }
            case ACTION_CLEAR -> {
                if (p.available() < 4 + 2 + 1) return;
                final int tintKey = p.readInt();
                final short prismPos = p.readShort();
                final byte layer = p.readByte();
                clear(player, tintKey);
            }
            default -> { }
        }
    }

    private void confirm(Character player, Client c, int tintKey, int hue, int chroma, int bright,
                         short prismPos, byte layer) {
        if (!validTint(hue, chroma, bright)) {
            log.warn("[ColoringPrism] CONFIRM rejected: invalid tint char={} key={} h={} c={} b={}",
                    player.getId(), tintKey, hue, chroma, bright);
            player.sendPacket(ColoringPrismPackets.result(
                    ColoringPrismPackets.RESULT_INVALID_TINT,
                    I18nUtil.getMessage("ColoringPrism.invalidTint")));
            player.sendPacket(ColoringPrismPackets.dyeList(player.getId()));
            return;
        }
        if (!isValidTarget(player, tintKey)) {
            log.warn("[ColoringPrism] CONFIRM rejected: invalid target char={} key={}", player.getId(), tintKey);
            player.sendPacket(ColoringPrismPackets.result(
                    ColoringPrismPackets.RESULT_INVALID_TARGET,
                    I18nUtil.getMessage("ColoringPrism.invalidTarget")));
            player.sendPacket(ColoringPrismPackets.dyeList(player.getId()));
            return;
        }

        final boolean identity = hue == 0 && chroma == 0 && bright == 0;
        if (identity) {
            // 还原/归零免费，不消耗七彩棱镜。
            ColoringPrismStorage.get().delete(player.getId(), tintKey);
            log.info("[ColoringPrism] RESTORE(free) char={} key={} layer={}", player.getId(), tintKey, layer);
            player.sendPacket(ColoringPrismPackets.result(
                    ColoringPrismPackets.RESULT_RESTORED,
                    I18nUtil.getMessage("ColoringPrism.restored")));
            broadcastFull(player);
            return;
        }

        short prism = findPrism(player, prismPos);
        if (prism == 0) {
            String msg = I18nUtil.getMessage("ColoringPrism.needPrism");
            player.sendPacket(ColoringPrismPackets.result(ColoringPrismPackets.RESULT_NO_PRISM, msg));
            player.sendPacket(ColoringPrismPackets.dyeList(player.getId()));
            return;
        }
        InventoryManipulator.removeFromSlot(c, InventoryType.CASH, prism, (short) 1, false);

        final ColoringPrismDye dye = new ColoringPrismDye(player.getId(), tintKey, hue, chroma, bright);
        ColoringPrismStorage.get().upsert(dye);
        log.info("[ColoringPrism] CONFIRM char={} key={} h={} c={} b={} layer={}",
                player.getId(), tintKey, hue, chroma, bright, layer);

        player.sendPacket(ColoringPrismPackets.result(
                ColoringPrismPackets.RESULT_OK,
                I18nUtil.getMessage("ColoringPrism.success")));
        broadcastFull(player);
    }

    private void clear(Character player, int tintKey) {
        if (!isValidTarget(player, tintKey)) return;
        ColoringPrismStorage.get().delete(player.getId(), tintKey);
        log.info("[ColoringPrism] CLEAR char={} key={}", player.getId(), tintKey);
        player.sendPacket(ColoringPrismPackets.result(
                ColoringPrismPackets.RESULT_RESTORED,
                I18nUtil.getMessage("ColoringPrism.restored")));
        broadcastFull(player);
    }

    /** 向本人发完整 DYE_LIST，并向同图他人广播该角色的完整 DYE_MERGE，防止覆盖旧染色。 */
    private static void broadcastFull(Character player) {
        player.sendPacket(ColoringPrismPackets.dyeList(player.getId()));
        if (player.getMap() != null) {
            player.getMap().broadcastMessage(player,
                    ColoringPrismPackets.dyeMerge(player.getId()), false);
        }
    }

    private static short findPrism(Character player, short hintPos) {
        Inventory cash = player.getInventory(InventoryType.CASH);
        cash.lockInventory();
        try {
            if (hintPos > 0) {
                Item at = cash.getItem(hintPos);
                if (at != null && at.getItemId() == PRISM_ITEM) return hintPos;
            }
            for (Item item : cash.list())
                if (item.getItemId() == PRISM_ITEM) return item.getPosition();
        } finally {
            cash.unlockInventory();
        }
        return 0;
    }

    /** 校验目标确实属于该角色（覆盖全部 11 页签目标空间）。 */
    private static boolean isValidTarget(Character player, int key) {
        if (ColoringPrismStorage.isLook(key) || ColoringPrismStorage.isWeaponFx(key)) return true;
        if (ColoringPrismStorage.isDamageSkin(key)) return true;
        if (ColoringPrismStorage.isSkill(key)) {
            Skill skill = SkillFactory.getSkill(key - ColoringPrismStorage.SKILL_BIAS);
            return skill != null && player.getSkillLevel(skill) > 0;
        }
        if (ColoringPrismStorage.isEffect(key)) {
            return ownsItem(player, key - ColoringPrismStorage.EFFECT_BIAS, true, false);
        }
        if (ColoringPrismStorage.isCashEffect(key)) {
            return ownsItem(player, key, true, false);
        }
        if (ColoringPrismStorage.isPet(key)) {
            for (Pet pet : player.getPets()) {
                if (pet != null && pet.getItemId() == key) return true;
            }
            return ownsItem(player, key, true, false);
        }
        if (ColoringPrismStorage.isChair(key)) {
            return ownsItem(player, key, false, true);
        }
        return ownsItem(player, key, false, false);
    }

    private static boolean ownsItem(Character player, int itemId, boolean allowCash, boolean allowSetup) {
        for (InventoryType type : InventoryType.values()) {
            boolean check = type == InventoryType.EQUIPPED
                    || type == InventoryType.EQUIP
                    || (allowCash && type == InventoryType.CASH)
                    || (allowSetup && type == InventoryType.SETUP);
            if (!check) continue;
            Inventory inv = player.getInventory(type);
            inv.lockInventory();
            try {
                for (Item item : inv.list()) {
                    if (item == null || item.getItemId() != itemId) continue;
                    if (type == InventoryType.CASH || type == InventoryType.SETUP) return true;
                    if (item instanceof Equip) return true;
                }
            } finally {
                inv.unlockInventory();
            }
        }
        return false;
    }

    private static boolean validTint(int hue, int chroma, int bright) {
        boolean hueOk = (hue >= 0 && hue <= 359) || (hue >= -360 && hue <= -1);
        return hueOk && chroma >= -100 && chroma <= 100 && bright >= -100 && bright <= 100;
    }

    @Override
    public boolean validateState(Client c) {
        return true;
    }
}
