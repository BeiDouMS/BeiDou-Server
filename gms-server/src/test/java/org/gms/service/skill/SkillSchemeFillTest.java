package org.gms.service.skill;

import com.alibaba.fastjson2.JSON;
import com.mybatisflex.core.query.QueryWrapper;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.controller.SkillSchemeController;
import org.gms.dao.entity.SkillSchemeDO;
import org.gms.dao.entity.SkillSchemeEntryDO;
import org.gms.dao.mapper.SkillSchemeEntryMapper;
import org.gms.dao.mapper.SkillSchemeMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.SubmitBody;
import org.gms.server.StatEffect;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class SkillSchemeFillTest {
    private final SkillSchemeMapper headers = mock(SkillSchemeMapper.class);
    private final SkillSchemeEntryMapper rows = mock(SkillSchemeEntryMapper.class);
    private final SkillSchemeManager manager = mock(SkillSchemeManager.class);
    private final SkillSchemeService service = new SkillSchemeService(headers, rows, manager);
    private final SkillSchemeController api = new SkillSchemeController(service);
    private final SkillSchemeDO baseline = SkillSchemeDO.builder().id(1L).kind("CLIENT_BASELINE")
            .locked(1).active(0).contentHash("original").build();

    private static SkillSchemeEntryDO old(int level, String fields) {
        return SkillSchemeEntryDO.builder().id((long) level).schemeId(1L).skillId(5321001)
                .skillLevel(level).fieldsJson(fields).build();
    }

    private static Skill cannon() {
        Skill skill = mock(Skill.class);
        when(skill.getId()).thenReturn(5321001);
        when(skill.getMaxLevel()).thenReturn(2);
        StatEffect effect = mock(StatEffect.class);
        when(effect.getRawFields()).thenReturn(Set.of("damage", "mpCon", "cooltime", "pad"));
        when(effect.getDamage()).thenReturn(394);
        when(effect.getCooldown()).thenReturn(60);
        when(effect.getMpCon()).thenReturn((short) 350);
        when(effect.getWatk()).thenReturn((short) 12);
        when(skill.getBaseEffect(anyInt())).thenReturn(effect);
        return skill;
    }

    @Test
    void onlyTheUnpublishedSoleBaselineCanBeExtended() {
        when(headers.selectListByQuery(any())).thenReturn(List.of());
        assertThrows(BizException.class, () -> service.fillBaseline(1));
        when(headers.selectListByQuery(any())).thenReturn(List.of(baseline));
        assertThrows(BizException.class, () -> service.fillBaseline(2));
        baseline.setActive(1);
        assertThrows(BizException.class, () -> service.fillBaseline(1));
        baseline.setActive(0);
        baseline.setLocked(0);
        assertThrows(BizException.class, () -> service.fillBaseline(1));
        baseline.setLocked(1);
        var draft = SkillSchemeDO.builder().id(2L).kind("EDITABLE").active(0).locked(0).build();
        when(headers.selectListByQuery(any())).thenReturn(List.of(baseline, draft));
        assertThrows(BizException.class, () -> service.fillBaseline(1));
        when(headers.selectListByQuery(any())).thenReturn(List.of(draft));
        assertThrows(BizException.class, () -> service.fillBaseline(2));
        verifyNoInteractions(rows, manager);
    }

    @Test
    void requestCannotReplaceTheTemplateOrForceAnOverwrite() {
        assertThrows(BizException.class, () -> api.fillBaseline(new SubmitBody<>("a",
                Map.of("schemeId", 1, "force", true))));
        assertThrows(BizException.class, () -> api.fillBaseline(new SubmitBody<>("b", Map.of("schemeId", 1.5))));
        verifyNoInteractions(headers, rows, manager);
    }

    @Test
    void fillsOnlyAbsentFieldsAndLevelsWithRawBaseValuesThenBecomesANoop() {
        var skill = cannon();
        when(headers.selectListByQuery(any())).thenReturn(List.of(baseline));
        when(headers.update(any())).thenReturn(1);
        when(rows.insertSelective(any())).thenReturn(1);
        when(rows.update(any())).thenReturn(1);
        var first = old(1, "{\"damage\":777,\"mpCon\":null,\"legacy\":3}");
        when(rows.selectListByQuery(any())).thenReturn(List.of(first));
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(SkillFactory::getSkills).thenReturn(Map.of(5321001, skill));
            var result = api.fillBaseline(new SubmitBody<>("fill", Map.of("schemeId", 1)));
            assertEquals("fill", result.getResponseId());
            assertEquals(Map.of("insertedLevels", 1, "extendedLevels", 1, "addedFields", 6), result.getData());
            var order = inOrder(headers, rows);
            var lock = ArgumentCaptor.forClass(QueryWrapper.class);
            order.verify(headers).selectListByQuery(lock.capture());
            assertTrue(lock.getValue().from("skill_scheme").toSQL().toLowerCase(Locale.ROOT).contains("for update"));
            order.verify(rows).selectListByQuery(lock.capture());
            assertTrue(lock.getValue().from("skill_scheme_entry").toSQL().toLowerCase(Locale.ROOT).contains("for update"));
            var updated = ArgumentCaptor.forClass(SkillSchemeEntryDO.class);
            var inserted = ArgumentCaptor.forClass(SkillSchemeEntryDO.class);
            order.verify(rows).update(updated.capture());
            order.verify(rows).insertSelective(inserted.capture());
            order.verify(headers).update(baseline);
            var fields = JSON.parseObject(updated.getValue().getFieldsJson());
            assertEquals(1L, updated.getValue().getId());
            assertEquals(777, fields.getIntValue("damage"));
            assertTrue(fields.containsKey("mpCon") && fields.get("mpCon") == null);
            assertEquals(3, fields.getIntValue("legacy"));
            assertEquals(12, fields.getIntValue("watk"));
            assertEquals(60, fields.getIntValue("cooltime"));
            assertEquals(2, inserted.getValue().getSkillLevel());
            assertEquals(1L, inserted.getValue().getSchemeId());
            assertEquals(Map.of("damage", 394, "mpCon", 350, "cooltime", 60, "watk", 12),
                    JSON.parseObject(inserted.getValue().getFieldsJson()));
            verify(skill, never()).getEffect(anyInt());
            assertNotEquals("original", baseline.getContentHash());
            assertEquals(0, baseline.getActive());
            assertEquals(1, baseline.getLocked());
            when(rows.selectListByQuery(any())).thenReturn(List.of(old(1, updated.getValue().getFieldsJson()),
                    old(2, inserted.getValue().getFieldsJson())));
            clearInvocations(headers, rows);
            assertEquals(Map.of("insertedLevels", 0, "extendedLevels", 0, "addedFields", 0), service.fillBaseline(1));
            verify(rows, never()).update(any());
            verify(rows, never()).insertSelective(any());
            verify(rows, never()).deleteByQuery(any());
            verify(headers, never()).update(any());
            verifyNoInteractions(manager);
        }
    }

    @Test
    void rejectsIncompleteFactoryAndFailedWrites() {
        var skill = cannon();
        when(headers.selectListByQuery(any())).thenReturn(List.of(baseline));
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(SkillFactory::getSkills).thenReturn(Map.of());
            assertThrows(BizException.class, () -> service.fillBaseline(1));
            verifyNoInteractions(rows);
            factory.when(SkillFactory::getSkills).thenReturn(Map.of(5321001, skill));
            when(rows.selectListByQuery(any())).thenReturn(List.of());
            when(rows.insertSelective(any())).thenReturn(0);
            assertThrows(BizException.class, () -> service.fillBaseline(1));
            verify(headers, never()).update(any());
            verifyNoInteractions(manager);
        }
    }
}
