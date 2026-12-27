package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.manager.ServerManager;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.server.cashshop.CashShopCatalog;
import org.gms.server.cashshop.CashShopClickType;
import org.gms.server.cashshop.CashShopWindowPackets;
import org.gms.server.cashshop.CashShopWindowPurchase;
import org.gms.service.WindowCashShopService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * CP 0x3730 — 窗口版现金商城操作（不进入商城 Stage）。
 * <p>
 * 移植自 S10。S9 的 i18n 资源缺少 CashShopWindow.expandSlots.* 五个 key，
 * 为避免运行时 NoSuchMessageException，提示文案暂以字面量给出（语义与 S10 完全一致）；
 * 待 S9 i18n 资源同步后再切回 I18nUtil.getMessage。
 */
public final class CashShopWindowHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(CashShopWindowHandler.class);

    @Override
    public void handlePacket(InPacket p, Client c) {
        // 2026-12-17 全空诊断：入口/早退/action 三处 INFO，区分「handler 没被调用 /
        // isOpened 早退 / 走到具体 action」。验证完可删。
        log.info("[CSWIN-DIAG] handlePacket entered, available={}", p.available());
        final Character chr = c.getPlayer();
        if (chr == null) {
            log.info("[CSWIN-DIAG] drop: player null");
            return;
        }
        if (chr.getCashShop().isOpened()) {
            log.info("[CSWIN-DIAG] drop: isOpened=true chr={}", chr.getName());
            return;
        }

        final int action = p.readByte();
        log.info("[CSWIN-DIAG] dispatch action={} chr={}", action, chr.getName());
        switch (action) {
            case CashShopWindowPackets.ACTION_REQUEST_CATALOG -> sendCatalog(c, chr);
            case CashShopWindowPackets.ACTION_REQUEST_CATEGORY -> sendCategory(c, chr, p);
            case CashShopWindowPackets.ACTION_BUY -> buy(c, chr, p);
            case CashShopWindowPackets.ACTION_BUY_CART -> buyCart(c, chr, p);
            case CashShopWindowPackets.ACTION_CLICK_CATEGORY -> clickCategory(c, chr, p);
            case CashShopWindowPackets.ACTION_EXPAND_SLOTS -> expandSlots(c, chr, p);
            default -> log.warn("Cash Shop window: unhandled action {}", action);
        }
    }

    public static void sendCatalog(Client c, Character chr) {
        try {
            final WindowCashShopService svc =
                    ServerManager.getApplicationContext().getBean(WindowCashShopService.class);
            c.sendPacket(CashShopWindowPackets.taxonomy(svc.buildTaxonomy(chr)));
        } catch (Exception e) {
            log.warn("Cash Shop taxonomy skipped: {}", e.toString());
            c.sendPacket(CashShopWindowPackets.taxonomy(List.of()));
        }
        c.sendPacket(CashShopWindowPackets.index(CashShopCatalog.index()));
        c.sendPacket(CashShopWindowPackets.cash(chr));
    }

    private void sendCategory(Client c, Character chr, InPacket p) {
        if (p.available() < 2) {
            return;
        }
        final int tab = p.readByte() & 0xFF;
        final int cat = p.readByte() & 0xFF;
        try {
            final WindowCashShopService svc =
                    ServerManager.getApplicationContext().getBean(WindowCashShopService.class);
            if (!svc.canAccessLegacyBucket(chr, tab, cat)) {
                for (Packet packet : CashShopWindowPackets.category(tab, cat, List.of())) {
                    c.sendPacket(packet);
                }
                return;
            }
        } catch (Exception ignored) {
            // fall through
        }
        for (Packet packet : CashShopWindowPackets.category(tab, cat, CashShopCatalog.bucket(tab, cat))) {
            c.sendPacket(packet);
        }
    }

    private void clickCategory(Client c, Character chr, InPacket p) {
        if (p.available() < 4) {
            return;
        }
        final int categoryId = p.readInt();
        try {
            final WindowCashShopService svc =
                    ServerManager.getApplicationContext().getBean(WindowCashShopService.class);
            final CashShopClickType type = svc.resolveClickType(chr, categoryId);
            // OPEN_WINDOW / SHOW_ITEMS 由客户端处理；SEND_PACKET 等服务端可在此扩展白名单
            if (type == CashShopClickType.SEND_PACKET) {
                log.info("Cash Shop SEND_PACKET click categoryId={} chr={}", categoryId, chr.getName());
            }
        } catch (Exception e) {
            log.warn("Cash Shop clickCategory failed: {}", e.toString());
        }
    }

    private void buy(Client c, Character chr, InPacket p) {
        if (p.available() < 4) {
            return;
        }
        final int itemId = p.readInt();
        final CashShopWindowPurchase.Result r =
                CashShopWindowPurchase.buy(c, chr, new int[]{itemId});
        c.sendPacket(CashShopWindowPackets.buyResult(r.code(), itemId));
        if (r.ok()) {
            c.sendPacket(CashShopWindowPackets.cash(chr));
        }
    }

    private void buyCart(Client c, Character chr, InPacket p) {
        if (p.available() < 1) {
            return;
        }
        final int count = p.readByte() & 0xFF;
        if (count <= 0 || count > CashShopWindowPurchase.MAX_CART || p.available() < count * 4) {
            c.sendPacket(CashShopWindowPackets.cartResult(
                    CashShopWindowPackets.BUY_BAD_CART, 0, 0, 0));
            return;
        }
        final int[] sns = new int[count];
        for (int i = 0; i < count; i++) {
            sns[i] = p.readInt();
        }
        final CashShopWindowPurchase.Result r = CashShopWindowPurchase.buy(c, chr, sns);
        c.sendPacket(CashShopWindowPackets.cartResult(
                r.code(), r.failedSn(), r.delivered(), r.spent()));
        if (r.ok()) {
            c.sendPacket(CashShopWindowPackets.cash(chr));
        }
    }

    /**
     * 背包「扩充」：cashType(int) + invType(byte)。成功走 INVENTORY_GROW（gainSlots update）+ 刷新点券。
     * 文案与 S10 i18n 一致，S9 暂无对应 i18n key，暂时字面量（见类注释）。
     */
    private void expandSlots(Client c, Character chr, InPacket p) {
        if (p.available() < 5) {
            return;
        }
        final int cashType = p.readInt();
        final int invType = p.readByte() & 0xFF;
        final CashShopWindowPurchase.ExpandResult r =
                CashShopWindowPurchase.expandInventorySlots(chr, cashType, invType);
        switch (r) {
            case OK -> c.sendPacket(CashShopWindowPackets.cash(chr));
            case NO_NX -> chr.dropMessage(1, "点券不足，无法扩展背包。");
            case FULL -> chr.dropMessage(1, "该背包栏已达上限，无法继续扩展。");
            case CASH_TAB -> chr.dropMessage(1, "现金栏无法通过此方式扩展。");
            case BAD_TYPE -> chr.dropMessage(1, "无法扩展该背包栏。");
            case FAILED -> chr.dropMessage(1, "背包扩展失败，请稍后再试。");
        }
    }
}
