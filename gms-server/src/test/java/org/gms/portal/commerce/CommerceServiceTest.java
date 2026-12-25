package org.gms.portal.commerce;

import org.gms.dao.entity.CdkBatchDO;
import org.gms.dao.entity.CdkCodeDO;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.dao.mapper.CommerceMapper;
import org.gms.exception.BizException;
import org.gms.portal.PortalOwnership;
import org.gms.portal.commerce.Commerce.Collection;
import org.gms.portal.commerce.Commerce.OrderView;
import org.gms.portal.commerce.Commerce.Product;
import org.gms.portal.commerce.Commerce.Purchase;
import org.gms.portal.commerce.Commerce.Redemption;
import org.gms.portal.commerce.Commerce.Review;
import org.gms.portal.commerce.Commerce.Trade;
import org.gms.service.GiftBagService;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.sql.Timestamp;
import java.util.List;

import static org.gms.portal.commerce.Commerce.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommerceServiceTest extends CommerceTestContext {
    private final CommerceMapper orders = mock(CommerceMapper.class);
    private final CommerceGameMapper game = mock(CommerceGameMapper.class);
    private final PortalOwnership ownership = mock(PortalOwnership.class);
    private final CommerceDelivery delivery = mock(CommerceDelivery.class);
    private final CommerceService service = new CommerceService(orders, game, ownership, delivery, mock(GiftBagService.class));

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private Trade sample(String state) {
        Trade trade = new Trade();
        trade.setOrderNo("abc");
        trade.setAccountId(10);
        trade.setCharacterId(20);
        trade.setKind("TOPUP");
        trade.setPrice(1500);
        trade.setAmount(15);
        trade.setStatus(state);
        trade.setCreatedAt(new Timestamp(0));
        trade.setUpdatedAt(new Timestamp(1));
        return trade;
    }

    private void admin(int id) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "operator", "unused", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        when(orders.administrator("operator")).thenReturn(id);
    }

    @Test
    void collectionChecksPriceBuyerAndUniqueReferenceBeforeReview() {
        Trade trade = sample(AWAITING);
        when(orders.lock("abc", null)).thenReturn(trade);
        Collection request = new Collection(" bank-012 ", 1500, "ok");
        admin(10);
        assertThrows(BizException.class, () -> service.receive("abc", request));
        admin(30);
        assertThrows(BizException.class, () -> service.receive("abc", new Collection("bank-012", 1, "ok")));
        verify(orders, never()).move(any(), anyString(), anyString());
        when(orders.move(trade, REVIEW, "ok")).thenThrow(new DuplicateKeyException("duplicate"));
        assertThrows(BizException.class, () -> service.receive("abc", request));
        assertEquals("BANK-012", trade.getPaymentRef());
        verifyNoInteractions(delivery);
    }

    @Test
    void separateAccountsAndExplicitReviewAreRequired() {
        Trade trade = sample(REVIEW);
        trade.setReceivedBy(30);
        trade.setPaymentRef("BANK-012");
        when(orders.lock("abc", null)).thenReturn(trade);
        Review approval = new Review(true, "ok");
        admin(30);
        assertThrows(BizException.class, () -> service.review("abc", approval));
        admin(10);
        assertThrows(BizException.class, () -> service.review("abc", approval));
        admin(40);
        assertThrows(BizException.class, () -> service.review("abc", new Review(null, "ok")));
        when(orders.move(trade, PENDING, "ok")).thenReturn(1);
        when(orders.audit("abc", PENDING, "ADMIN:40", "ok")).thenReturn(1);
        Trade approved = sample(PENDING);
        approved.setReceivedBy(30);
        approved.setReviewedBy(40);
        when(orders.lock("abc", 10)).thenReturn(approved);
        assertEquals(PENDING, service.review("abc", approval).status());
        assertEquals(40, trade.getReviewedBy());
        verify(orders).move(trade, PENDING, "ok");
        verifyNoInteractions(delivery);
    }

    @Test
    void paymentDataAndInternalReasonAreNeverReturnedToPlayers() {
        Trade trade = sample(DELIVERED);
        trade.setReason("internal");
        trade.setReceivedBy(30);
        trade.setReviewedBy(40);
        trade.setPaymentRef("BANK-012");
        trade.setPackageIds("8,10");
        when(ownership.accountId()).thenReturn(10);
        when(orders.lock("abc", 10)).thenReturn(trade);
        OrderView view = service.claim("abc");
        assertAll(() -> assertNull(view.reason()), () -> assertNull(view.paymentRef()),
                () -> assertNull(view.receivedBy()), () -> assertNull(view.reviewedBy()),
                () -> assertNull(view.accountId()), () -> assertEquals("8,10", view.packageIds()));
        verify(ownership).requireCharacter(20);
        verifyNoInteractions(delivery, game);
    }

    @Test
    void unapprovedOrTransferredCharacterCannotReceiveAssets() {
        Trade trade = sample(REVIEW);
        trade.setReceivedBy(30);
        trade.setPaymentRef("BANK-012");
        when(ownership.accountId()).thenReturn(10);
        when(orders.lock("abc", 10)).thenReturn(trade);
        assertThrows(BizException.class, () -> service.claim("abc"));
        trade.setStatus(PENDING);
        assertThrows(BizException.class, () -> service.claim("abc"));
        trade.setReviewedBy(40);
        when(game.lockAccount(10)).thenReturn(0);
        when(game.lockCharacter(10, 20)).thenReturn(null);
        assertThrows(BizException.class, () -> service.claim("abc"));
        verifyNoInteractions(delivery);
    }

    @Test
    void missingAuditRollsBackAfterDeliveryInsteadOfAcknowledging() {
        Trade trade = sample(PENDING);
        trade.setReceivedBy(30);
        trade.setPaymentRef("BANK-012");
        trade.setReviewedBy(40);
        when(ownership.accountId()).thenReturn(10);
        when(ownership.owns(10, 20)).thenReturn(true);
        when(orders.lock("abc", 10)).thenReturn(trade);
        when(game.lockAccount(10)).thenReturn(0);
        when(game.lockCharacter(10, 20)).thenReturn("player");
        when(orders.move(trade, DELIVERED, "")).thenReturn(1);
        // 使用真实 Spring 事务拦截器和模拟事务管理器，不访问游戏数据库。
        PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
        SimpleTransactionStatus status = new SimpleTransactionStatus();
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(status);
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        ProxyFactory proxy = new ProxyFactory(service);
        proxy.addAdvice(interceptor);
        CommerceService transactional = (CommerceService) proxy.getProxy();
        assertThrows(BizException.class, () -> transactional.claim("abc"));
        verify(delivery).requireOffline(10, 0);
        verify(delivery).apply(trade, null, "PLAYER:10");
        verify(manager).rollback(status);
        verify(manager, never()).commit(any());
    }

    @Test
    void retryReturnsOriginalOrderAndRejectsReusingTheKeyForAnotherVersion() {
        Trade previous = sample(AWAITING);
        previous.setFingerprint(digest("product:20:1:2"));
        when(ownership.requireCharacter(20)).thenReturn(10);
        when(game.lockAccount(10)).thenReturn(1);
        when(orders.byKey(10, "request-1")).thenReturn(previous);
        assertEquals("abc", service.purchase(new Purchase(20, 1, 2, "request-1")).orderNo());
        assertThrows(BizException.class, () -> service.purchase(new Purchase(20, 1, 3, "request-1")));
        verify(orders, never()).insertTrade(any());
        verifyNoInteractions(delivery);
    }

    @Test
    void publicationRejectsMissingAndOversizedItemStacksWithoutIssuingThem() {
        var provider = mock(ItemInformationProvider.class);
        String json = "{\"items\":[{\"id\":2000000,\"qty\":2}]}";
        try (var lookup = mockStatic(ItemInformationProvider.class)) {
            lookup.when(ItemInformationProvider::getInstance).thenReturn(provider);
            assertThrows(BizException.class, () -> CommerceDelivery.validateDeliverable(json, false));
            when(provider.itemExists(2000000)).thenReturn(true);
            when(provider.getSlotMax(null, 2000000)).thenReturn((short) 1, (short) 2);
            assertThrows(BizException.class, () -> CommerceDelivery.validateDeliverable(json, false));
            assertDoesNotThrow(() -> CommerceDelivery.validateDeliverable(json, false));
        }
    }

    @Test
    void draftCannotRetainADeletedBagReference() {
        admin(3);
        Product p = new Product();
        p.setTitle("sample");
        p.setKind("GIFT");
        p.setGiftBagId(3L);
        p.setEnabled(false);
        assertThrows(BizException.class, () -> service.save(p));
        verify(game).lockBag(3L);
        verify(orders, never()).insertProduct(any());
        assertDoesNotThrow(() -> CommerceDelivery.validateRewardJson("{\"nx\":1}", false));
        assertThrows(BizException.class, () -> CommerceDelivery.validateRewardJson("{}", false));
    }

    @Test
    void productTypesHaveSeparateCurrencyAndRewardRules() {
        Product product = new Product();
        product.setTitle("sample");
        product.setKind("TOPUP");
        product.setPrice(1500);
        product.setAmount(15);
        assertDoesNotThrow(() -> validate(product));
        product.setKind("MEMBER");
        assertThrows(BizException.class, () -> validate(product));
        product.setDurationDays(30);
        product.setAmount(0);
        assertDoesNotThrow(() -> validate(product));
        product.setKind("GIFT");
        product.setGiftBagId(3L);
        product.setDurationDays(0);
        assertThrows(BizException.class, () -> validate(product));
        product.setPrice(0);
        assertDoesNotThrow(() -> validate(product));
    }

    @Test
    void cdkLostRaceCannotIssueRewardOrSaveClearText() {
        String value = "00112233445566778899";
        Redemption request = new Redemption(20, value, "request-2");
        assertFalse(request.toString().contains(value));
        when(ownership.requireCharacter(20)).thenReturn(10);
        when(ownership.owns(10, 20)).thenReturn(true);
        when(game.lockAccount(10)).thenReturn(0);
        when(game.lockCharacter(10, 20)).thenReturn("player");
        when(game.batchId(value)).thenReturn(11L);
        when(game.lockBatch(11L)).thenReturn(CdkBatchDO.builder().id(11L).rechargeAmount(1).build());
        when(game.lockCode(value)).thenReturn(CdkCodeDO.builder().id(9L).batchId(11L).status(0).build());
        when(game.takeCode(9L, 20, "player", "")).thenReturn(0);
        assertThrows(BizException.class, () -> service.redeem(request));
        verify(game, never()).takeBatch(anyLong());
        verify(orders, never()).insertTrade(any());
        verify(delivery, never()).apply(any(), any(), any());
    }
}
