package org.gms.service;

import com.mybatisflex.core.query.QueryWrapper;
import org.gms.client.Character;
import org.gms.dao.entity.CharactersDO;
import org.gms.dao.entity.CooldownsDO;
import org.gms.dao.mapper.CharactersMapper;
import org.gms.dao.mapper.CooldownsMapper;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

import static org.gms.server.HeroOrigin.SLASH;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class HeroOriginCooldownTest {
    private final CharactersMapper characters = mock(CharactersMapper.class);
    private final CooldownsMapper cooldowns = mock(CooldownsMapper.class);
    private final HeroOriginCooldown store = new HeroOriginCooldown(characters, cooldowns);

    private static CooldownsDO row(int id, int skill, long start, long length) {
        return CooldownsDO.builder().id(id).charid(7).skillid(skill).starttime(start).length(length).build();
    }

    @Test void repeatedLoginWithoutDisconnectKeepsTheSameDeadlineAndConsumesOtherRowsOnce() {
        Character first = mock(Character.class);
        Character second = mock(Character.class);
        var saved = row(2, SLASH, 1000, 360000);
        HeroOriginCooldown.restore(first, cooldowns, List.of(row(1, SLASH, 500, 360000), saved,
                row(3, 1121008, 1200, 30000), row(4, 5221999, 0, 8500), row(5, 1121006, 123, 500)), 12000);
        verify(first).giveCoolDowns(SLASH, 1000, 360000);
        verify(first).giveCoolDowns(1121008, 1200, 30000);
        verify(first).giveCoolDowns(5221999, 0, 8500);
        verifyNoMoreInteractions(first);
        verify(cooldowns).deleteBatchByIds(List.of(1, 3, 4, 5));
        HeroOriginCooldown.restore(second, cooldowns, List.of(saved), 360999);
        verify(second).giveCoolDowns(SLASH, 1000, 360000);
        verifyNoMoreInteractions(cooldowns);
    }

    @Test void exactExpiryIsNotRestoredAndAnEmptyListDoesNotIssueADelete() {
        var hero = mock(Character.class);
        HeroOriginCooldown.restore(hero, cooldowns, List.of(), 361000);
        HeroOriginCooldown.restore(hero, cooldowns, List.of(row(27, SLASH, 1000, 360000)), 361000);
        verify(cooldowns).deleteBatchByIds(List.of(27));
        verifyNoMoreInteractions(cooldowns);
        verifyNoInteractions(hero);
    }

    @Test void olderShutdownSnapshotIsStillRestorableWithoutExtendingTheCooldown() {
        var hero = mock(Character.class);
        HeroOriginCooldown.restore(hero, cooldowns,
                List.of(row(16, SLASH, 289322, 71678), row(17, SLASH, 12000, 30000)), 330000);
        verify(hero).giveCoolDowns(SLASH, 289322, 71678);
        verifyNoMoreInteractions(hero);
        verify(cooldowns).deleteBatchByIds(List.of(17));
    }

    @Test void missingCharacterNeverCreatesAnOrphan() {
        assertNull(store.reserve(7, 100, 360000));
        verifyNoInteractions(cooldowns);
    }

    @Test void durableRowsBlockDuplicateCastsAndExpireAtTheMillisecondBoundary() {
        long now = System.currentTimeMillis() + 60000;
        when(characters.selectOneByQuery(any(QueryWrapper.class))).thenReturn(CharactersDO.builder().id(7).build());
        var old = row(35, SLASH, now - 360000, 360000);
        when(cooldowns.selectListByQuery(any(QueryWrapper.class))).thenReturn(List.of(old));
        assertNull(store.reserve(7, now - 1, 360000));
        verify(cooldowns, never()).insert(any(CooldownsDO.class));
        verify(cooldowns, never()).deleteBatchByIds(any());
        doAnswer(call -> {
            call.<CooldownsDO>getArgument(0).setId(36);
            return 1;
        }).when(cooldowns).insert(any(CooldownsDO.class));
        var saved = store.reserve(7, now, 360000);
        assertEquals(row(36, SLASH, now, 360000), saved);
        verify(cooldowns).deleteBatchByIds(List.of(35));
        store.cancel(saved);
        verify(cooldowns).deleteByQuery(any(QueryWrapper.class));
    }
}
