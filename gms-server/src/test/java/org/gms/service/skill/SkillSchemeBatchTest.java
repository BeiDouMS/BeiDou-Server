package org.gms.service.skill;

import com.alibaba.fastjson2.JSON;
import com.mybatisflex.core.query.QueryWrapper;
import org.gms.controller.SkillSchemeController;
import org.gms.dao.entity.SkillSchemeDO;
import org.gms.dao.entity.SkillSchemeEntryDO;
import org.gms.dao.mapper.SkillSchemeEntryMapper;
import org.gms.dao.mapper.SkillSchemeMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.SubmitBody;
import org.gms.server.StatEffect;
import org.gms.service.skill.SkillSchemeFields.Change;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class SkillSchemeBatchTest {
    private final SkillSchemeMapper schemes = mock(SkillSchemeMapper.class);
    private final SkillSchemeEntryMapper entries = mock(SkillSchemeEntryMapper.class);
    private final SkillSchemeManager manager = mock(SkillSchemeManager.class);
    private final SkillSchemeService service = new SkillSchemeService(schemes, entries, manager);
    private final SkillSchemeDO baseline = header(1, 0, 1);
    private final SkillSchemeDO draft = header(2, 0, 0);
    private static final Change DAMAGE = new Change(7, 1, "damage", 10, 11);

    private static SkillSchemeDO header(long id, int active, int locked) {
        return SkillSchemeDO.builder().id(id).kind(id == 1 ? "CLIENT_BASELINE" : "EDITABLE")
                .baselineId(id == 1 ? null : 1L).active(active).locked(locked).build();
    }

    private static SkillSchemeEntryDO row(int level) {
        return SkillSchemeEntryDO.builder().id((long) level).schemeId(2L).skillId(7).skillLevel(level)
                .fieldsJson("{\"damage\":10,\"x\":9,\"mpCon\":4}").build();
    }

    private void writable() {
        when(schemes.selectListByQuery(any())).thenReturn(List.of(baseline, draft));
        when(schemes.update(any())).thenReturn(1);
        when(entries.update(any())).thenReturn(1);
    }

    @Test
    void controllerMergesFieldsAndCountsChangesNotRows() {
        writable();
        when(entries.selectOneByQuery(any())).thenReturn(row(1));
        var request = new SubmitBody<Map<String, Object>>("batch", Map.of("schemeId", 2, "changes", List.of(
                Map.of("skillId", 7, "level", 1, "field", "damage", "before", 10, "after", 11),
                Map.of("skillId", 7, "level", 1, "field", "x", "before", 9, "after", -4))));
        var result = new SkillSchemeController(service).batchUpdate(request);
        assertEquals("batch", result.getResponseId());
        assertEquals(Map.of("updated", 2), result.getData());
        var order = inOrder(schemes, entries);
        var headerLock = ArgumentCaptor.forClass(QueryWrapper.class);
        var entryLock = ArgumentCaptor.forClass(QueryWrapper.class);
        var updated = ArgumentCaptor.forClass(SkillSchemeEntryDO.class);
        order.verify(schemes).selectListByQuery(headerLock.capture());
        order.verify(entries).selectOneByQuery(entryLock.capture());
        order.verify(entries).update(updated.capture());
        order.verify(schemes).update(draft);
        String sql = headerLock.getValue().from("skill_scheme").toSQL().toLowerCase(Locale.ROOT).replace("`", "");
        assertTrue(sql.contains("order by id asc") && sql.contains("for update"), sql);
        assertTrue(entryLock.getValue().from("skill_scheme_entry").toSQL().toLowerCase(Locale.ROOT).contains("for update"));
        assertEquals(Map.of("damage", 11, "x", -4, "mpCon", 4), JSON.parseObject(updated.getValue().getFieldsJson()));
        verifyNoInteractions(manager);
    }

    @Test
    void staleLaterLevelAndMissingFieldsCauseNoPartialWrites() {
        writable();
        when(entries.selectOneByQuery(any())).thenReturn(row(1), row(2), row(1), null);
        var stale = new Change(7, 2, "x", 8, 7);
        assertThrows(BizException.class, () -> service.batchUpdate(2, List.of(stale, DAMAGE)));
        assertThrows(BizException.class, () -> service.batchUpdate(2, List.of(new Change(7, 1, "y", 0, 1))));
        assertThrows(BizException.class, () -> service.batchUpdate(2, List.of(DAMAGE)));
        verify(entries, never()).update(any());
        verify(schemes, never()).update(any());
        verifyNoInteractions(manager);
    }

    @Test
    void invalidOrRepeatedKeysNeverAcquireLocks() {
        for (var edits : List.of(List.of(DAMAGE, DAMAGE), Collections.nCopies(2001, DAMAGE),
                List.of(new Change(7, 1, "damage", null, 10)), List.of(new Change(7, 1, "mpCon", 4, 32768)),
                List.of(new Change(7, 0, "damage", 10, 11)), List.of(new Change(7, 256, "damage", 10, 11)))) {
            assertThrows(BizException.class, () -> service.batchUpdate(2, edits));
        }
        verifyNoInteractions(schemes, entries, manager);
    }

    @Test
    void singleRowEndpointPreservesUnspecifiedFieldsAndChecksOptionalBefore() {
        writable();
        when(entries.selectOneByQuery(any())).thenReturn(row(1));
        assertThrows(BizException.class, () -> service.updateEntry(2, 7, 1, Map.of("damage", 0), Map.of("damage", 9)));
        assertThrows(BizException.class, () -> service.updateEntry(2, 7, 1, Map.of("x", 1.2)));
        assertThrows(BizException.class, () -> service.updateEntry(2, 7, 1, Map.of("x", 1L << 40)));
        assertThrows(BizException.class, () -> service.updateEntry(2, 7, 1, Map.of("y", 6)));
        service.updateEntry(2, 7, 1, Map.of("damage", 0));
        var saved = ArgumentCaptor.forClass(SkillSchemeEntryDO.class);
        verify(entries).update(saved.capture());
        assertEquals(Map.of("damage", 0, "x", 9, "mpCon", 4), JSON.parseObject(saved.getValue().getFieldsJson()));
        assertEquals(0, service.batchUpdate(2, List.of(new Change(7, 1, "x", 9, 9))));
        verify(entries).update(any());
    }

    @Test
    void baselinePublishedAndFormerPublishedSchemesAreReadOnly() {
        for (SkillSchemeDO readOnly : List.of(baseline, header(2, 1, 0), header(2, 0, 1))) {
            when(schemes.selectListByQuery(any())).thenReturn(List.of(readOnly));
            assertThrows(BizException.class, () -> service.batchUpdate(readOnly.getId(), List.of(DAMAGE)));
            assertThrows(BizException.class, () -> service.updateEntry(readOnly.getId(), 7, 1, Map.of("damage", 0)));
        }
        verifyNoInteractions(entries, manager);
    }

    @Test
    void publishLocksBothOldAndNewAndAllowsCopyAsAnUnlockedDraft() {
        var active = header(3, 1, 0);
        when(schemes.selectListByQuery(any())).thenReturn(List.of(baseline, draft, active));
        when(schemes.update(any())).thenReturn(1);
        var prepared = new SkillSchemeManager.Prepared(1, Map.of(), null);
        when(manager.prepare(draft)).thenReturn(prepared);
        when(manager.publishAfterCommit(prepared)).thenReturn(4);
        assertEquals(4, service.activate(2));
        var order = inOrder(schemes, manager);
        order.verify(schemes).selectListByQuery(any());
        order.verify(manager).prepare(draft);
        order.verify(schemes).update(draft);
        order.verify(schemes).update(active);
        order.verify(manager).publishAfterCommit(prepared);
        assertEquals(1, draft.getActive());
        assertEquals(1, draft.getLocked());
        assertEquals(0, active.getActive());
        assertEquals(1, active.getLocked());
        var copy = service.copy(2, "draft");
        assertEquals(0, copy.getLocked());
        assertEquals(0, copy.getActive());
        assertEquals(1L, copy.getBaselineId());
    }

    @Test
    void previewTracksFirstPublishSwitchAndRollbackWithoutUnlockingOldVersions() {
        var newer = header(3, 0, 0);
        when(schemes.selectListByQuery(any())).thenReturn(List.of(baseline, draft, newer));
        when(schemes.update(any())).thenReturn(1);
        var empty = Map.of();
        var prepared = new SkillSchemeManager.Prepared(1, Map.of(), null);
        when(manager.prepare(any(), eq(empty))).thenReturn(prepared);

        service.activate(2, 0, empty);
        assertEquals(1, draft.getActive());
        assertEquals(1, draft.getLocked());
        assertThrows(BizException.class, () -> service.activate(3, 0, empty));
        verify(manager, never()).prepare(newer, empty);
        service.activate(3, 2, empty);
        assertEquals(0, draft.getActive());
        assertEquals(1, draft.getLocked());
        assertEquals(1, newer.getActive());
        assertEquals(1, newer.getLocked());

        service.activate(2, 3, empty);
        assertEquals(1, draft.getActive());
        assertEquals(0, newer.getActive());
        service.activate(1, 2, empty);
        assertEquals(1, baseline.getActive());
        assertEquals(0, draft.getActive());
        for (var version : List.of(baseline, draft, newer)) assertEquals(1, version.getLocked());
        verify(manager, times(4)).publishAfterCommit(prepared);
    }

    @Test
    void previewTokensArePairedAndAnEditedTargetAbortsBeforeAnyWrite() {
        writable();
        var controller = new SkillSchemeController(service);
        for (Map<String, Object> invalid : List.<Map<String, Object>>of(
                Map.of("schemeId", 2, "expectedActiveId", 0), Map.of("schemeId", 2, "expectedDiff", Map.of()),
                Map.of("schemeId", 2, "expectedActiveId", -1, "expectedDiff", Map.of()))) {
            assertThrows(BizException.class, () -> controller.activate(new SubmitBody<>("a", invalid)));
        }
        verifyNoInteractions(schemes, manager);
        var preview = Map.of("7", Map.of("1", Map.of("damage", List.of(10, 12))));
        var upgraded = new SubmitBody<Map<String, Object>>("b",
                Map.of("schemeId", 2, "expectedActiveId", 0, "expectedDiff", preview));
        when(manager.prepare(draft, preview)).thenThrow(new BizException("stale"));
        assertThrows(BizException.class, () -> controller.activate(upgraded));
        var order = inOrder(schemes, manager);
        order.verify(schemes).selectListByQuery(any());
        order.verify(manager).prepare(draft, preview);
        verify(schemes, never()).update(any());
        verify(manager, never()).publishAfterCommit(any());
    }

    @Test
    void baselineExportsRealPadMadAndCapitalizedProjectileKeysOnly() {
        StatEffect base = mock(StatEffect.class);
        when(base.getRawFields()).thenReturn(Set.of("pad", "mad", "BulletCount"));
        when(base.getMatk()).thenReturn((short) 15);
        when(base.getWatk()).thenReturn((short) 3);
        when(base.getBulletCount()).thenReturn((short) 5);
        assertEquals(Map.of("matk", 15, "watk", 3, "bulletCount", 5), SkillSchemeService.snapshotFields(base));
    }

    @Test
    void implicitAttackCountMustStayPositiveForBothWriteApis() {
        writable();
        var implicit = row(1);
        implicit.setFieldsJson("{\"bulletCount\":3}");
        var explicit = row(1);
        explicit.setFieldsJson("{\"bulletCount\":3,\"attackCount\":2}");
        when(entries.selectOneByQuery(any())).thenReturn(implicit, implicit, explicit);
        assertThrows(BizException.class, () -> service.updateEntry(2, 5321012, 1, Map.of("bulletCount", 0)));
        var changes = List.of(new Change(23001000, 1, "bulletCount", 3, 0));
        assertThrows(BizException.class, () -> service.batchUpdate(2, changes));
        verify(entries, never()).update(any());
        assertEquals(1, service.batchUpdate(2, changes));
    }

    @Test
    void failedPreparationDoesNotChangePublicationState() {
        writable();
        when(manager.prepare(draft)).thenThrow(new BizException("bad scheme"));
        assertThrows(BizException.class, () -> service.activate(2));
        verify(schemes, never()).update(any());
        verify(manager, never()).publishAfterCommit(any());
        assertEquals(0, draft.getActive());
    }

    @Test
    void secondWriteFailureRollsBackTheSpringTransaction() {
        writable();
        when(entries.selectOneByQuery(any())).thenReturn(row(1), row(2));
        when(entries.update(any())).thenReturn(1, 0);
        var transactions = new CountingTransactions();
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactions);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var proxy = new ProxyFactory(service);
        proxy.addAdvice(interceptor);
        var api = (SkillSchemeService) proxy.getProxy();
        assertThrows(BizException.class, () -> api.batchUpdate(2, List.of(DAMAGE, new Change(7, 2, "x", 9, 10))));
        verify(entries, times(2)).update(any());
        verify(schemes, never()).update(any());
        assertEquals(1, transactions.rollbacks);
        assertEquals(0, transactions.commits);
    }

    private static final class CountingTransactions extends AbstractPlatformTransactionManager {
        int rollbacks, commits;
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) {}
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }
}
