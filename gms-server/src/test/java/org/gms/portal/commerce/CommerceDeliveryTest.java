package org.gms.portal.commerce;

import org.gms.dao.entity.CharacterSponsorDO;
import org.gms.dao.mapper.CharacterSponsorMapper;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.dao.mapper.CommerceMapper;
import org.gms.exception.BizException;
import org.gms.portal.commerce.Commerce.Trade;
import org.gms.service.BattlePassService;
import org.gms.service.CdkService;
import org.gms.service.SponsorAuditService;
import org.gms.service.SponsorService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommerceDeliveryTest extends CommerceTestContext {
    private final CommerceGameMapper game = mock(CommerceGameMapper.class);
    private final CommerceMapper orders = mock(CommerceMapper.class);
    private final SponsorService sponsor = mock(SponsorService.class);
    private final BattlePassService pass = mock(BattlePassService.class);
    private final DataSource source = mock(DataSource.class);
    private final CommerceDelivery delivery = new CommerceDelivery(game, orders, sponsor, pass, source);

    private Trade sample(String kind) {
        Trade trade = new Trade();
        trade.setOrderNo("abc");
        trade.setCharacterId(20);
        trade.setAccountId(10);
        trade.setKind(kind);
        return trade;
    }

    private CharacterSponsorDO wallet(int total, int available) {
        return CharacterSponsorDO.builder().id(2L).characterId(20).totalSponsor(total).spendableSponsor(available).build();
    }

    @Test
    void unsupportedOrPartialBagsCannotSilentlyDropRewards() {
        String json = """
                {"nx":1,"maple":2,"meso":3,"items":[{"id":2000000,"qty":5,"period":3600}]}
                """;
        var parsed = CommerceDelivery.parse(json, false);
        assertEquals(2, parsed.maple());
        assertEquals(5, parsed.items().getFirst().quantity());
        assertEquals(3600, parsed.items().getFirst().period());
        for (String invalid : new String[] {"{}", "[]", "null", "{\"nx\":-1}", "{\"nx\":3.4}", "{\"nx\":1,\"nx\":2}",
                "{\"nx\":1,\"bonus\":2}", "{\"items\":[{\"id\":2000000,\"qty\":65536}]}",
                "{\"items\":[{\"id\":1000000,\"qty\":2}]}", "{\"items\":[{\"id\":5000000}]}"}) {
            assertThrows(BizException.class, () -> CommerceDelivery.parse(invalid, false));
        }
        assertTrue(CommerceDelivery.parse(null, true).items().isEmpty());
    }

    @Test
    void onlineOrChangingChannelNeverReachesCredit() {
        assertThrows(BizException.class, () -> delivery.requireOffline(10, 1));
        assertThrows(BizException.class, () -> delivery.requireOffline(10, 2));
        verifyNoInteractions(sponsor, game, orders, source);
    }

    @Test
    void outOfFundsAndOverflowAreDetectedBeforeAnyAssetChange() {
        Trade purchase = sample("MEMBER");
        purchase.setPrice(10);
        purchase.setDurationDays(30);
        when(game.lockSponsor(20)).thenReturn(wallet(100, 9), wallet(Integer.MAX_VALUE, 10));
        assertThrows(BizException.class, () -> delivery.apply(purchase, null, "PLAYER:10"));
        Trade recharge = sample("TOPUP");
        recharge.setAmount(1);
        assertThrows(BizException.class, () -> delivery.apply(recharge, null, "PLAYER:10"));
        verifyNoInteractions(sponsor, pass, orders, source);
    }

    @Test
    void recordsVerifiedBalanceAndDailySponsorWithoutMailForTopUp() {
        Trade recharge = sample("TOPUP");
        recharge.setAmount(10);
        when(game.lockSponsor(20)).thenReturn(wallet(100, 5), wallet(110, 15));
        when(game.lockExtension(20, 22, "每日赞助")).thenReturn("2");
        when(game.recordSponsor(10, 20, 10, 110, "TOPUP", "abc")).thenReturn(1);
        when(game.sponsorAudit(10, 20, "TOPUP", 10, "abc", "ADMIN:30")).thenReturn(1);
        when(orders.receipt("abc", null, "", 15, null)).thenReturn(1);
        delivery.apply(recharge, null, "ADMIN:30");
        verify(sponsor).recharge(20, 10);
        verify(pass).onSponsorRecharge(20, 10);
        verify(game).extension(20, 22, "每日赞助", "12");
        verify(orders).receipt("abc", null, "", 15, null);
        verifyNoInteractions(source);
    }

    @Test
    void missingDebitIsNotAcceptedAsDelivery() {
        Trade purchase = sample("MEMBER");
        purchase.setPrice(10);
        purchase.setDurationDays(30);
        when(game.lockSponsor(20)).thenReturn(wallet(100, 10));
        assertThrows(BizException.class, () -> delivery.apply(purchase, null, "PLAYER:10"));
        verify(sponsor).spend(20, 10);
        verify(game, never()).extension(anyInt(), anyInt(), anyString(), anyString());
        verifyNoInteractions(orders);
    }

    @Test
    void membershipExtendsFromLaterDateAndRejectsOverflow() {
        assertEquals(200L + 86400000L, CommerceDelivery.renew(200, 100, 1));
        assertEquals(200L + 86400000L, CommerceDelivery.renew(100, 200, 1));
        assertThrows(BizException.class, () -> CommerceDelivery.renew(Long.MAX_VALUE, 100, 1));
    }

    @Test
    void oldMembershipMenuCannotChargeAgainAfterTheDisplayedExpiryChanged() {
        CommerceMembership membership = new CommerceMembership(game, sponsor);
        when(game.lockCharacter(10, 20)).thenReturn("player");
        when(game.lockSponsor(20)).thenReturn(wallet(500, 200));
        when(game.lockExtension(20, 21, CommerceDelivery.MONTH_CARD)).thenReturn("123");
        assertFalse(membership.purchase(10, 20, ""));
        verifyNoInteractions(sponsor);
        verify(game, never()).extension(anyInt(), anyInt(), anyString(), anyString());
    }

    @Test
    void npcAndWebsiteUseTheSameMonthCardExtension() {
        CommerceMembership membership = new CommerceMembership(game, sponsor);
        when(game.lockCharacter(10, 20)).thenReturn("player");
        when(game.lockSponsor(20)).thenReturn(wallet(500, 200), wallet(500, 12));
        String previous = "4102444800000";
        String next = Long.toString(Long.parseLong(previous) + 30L * 86400000);
        when(game.lockExtension(20, 21, "super_monthcard_expire")).thenReturn(previous);
        when(game.sponsorAudit(10, 20, "CARD_BUY", -188, "NPC:" + next, "PLAYER:10")).thenReturn(1);
        assertTrue(membership.purchase(10, 20, previous));
        verify(sponsor).spend(20, 188);
        verify(game).extension(20, 21, "super_monthcard_expire", next);
    }

    @Test
    void deliveryMustShareCallingTransaction() throws ReflectiveOperationException {
        Transactional tx = CommerceDelivery.class.getMethod("apply", Trade.class, String.class, String.class)
                .getAnnotation(Transactional.class);
        assertEquals(Propagation.MANDATORY, tx.propagation());
        assertArrayEquals(new Class<?>[]{Exception.class}, tx.rollbackFor());
    }

    @Test
    void legacySponsorLocksBeforeUpdatingAndFailsOnLostWrite() {
        CharacterSponsorMapper mapper = mock(CharacterSponsorMapper.class);
        SponsorService actual = new SponsorService(mapper, game, null, null, null, null, null);
        CharacterSponsorDO row = wallet(100, 30);
        when(game.lockSponsor(20)).thenReturn(row);
        when(mapper.update(row)).thenReturn(0);
        assertThrows(IllegalStateException.class, () -> actual.spend(20, 10));
        var ordered = inOrder(game, mapper);
        ordered.verify(game).ensureSponsor(20);
        ordered.verify(game).lockSponsor(20);
        ordered.verify(mapper).update(row);
        assertEquals(20, row.getSpendableSponsor());
    }

    @Test
    void scriptEntryRollsBackBeforeReturningFailure() {
        PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
        SimpleTransactionStatus status = new SimpleTransactionStatus();
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(status);
        CdkService actual = new CdkService(null, game, manager, null, null, sponsor, pass, null, null,
                mock(SponsorAuditService.class));
        assertFalse(actual.redeemForScript("00112233445566778899", null, "").isSuccess());
        verify(manager).rollback(status);
        verify(manager, never()).commit(any());
        verifyNoInteractions(sponsor, pass);
    }
}
