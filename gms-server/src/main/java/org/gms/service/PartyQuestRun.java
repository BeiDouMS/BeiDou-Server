package org.gms.service;

import lombok.extern.slf4j.Slf4j;
import org.gms.dao.mapper.PartyQuestMapper.Member;
import org.gms.dao.mapper.PartyQuestMapper.Run;
import org.gms.manager.ServerManager;
import org.gms.server.TimerManager;
import org.gms.util.I18nUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** 生命周期跟随单个事件实例。只保存入场名单，不持有在线角色和地图对象。 */
@Slf4j
public final class PartyQuestRun {
    public record Denial(String messageKey, String memberName) {}
    private final Run run;
    private final Supplier<PartyQuestService> service;
    private final Map<Integer, Member> admitted = new LinkedHashMap<>();
    private final Map<Integer, Member> registered = new LinkedHashMap<>();
    private long started;
    private boolean cleared;

    public static PartyQuestRun create(String key, int world, int channel) {
        if (!PartyQuestService.manages(key)) return null;
        return new PartyQuestRun(new Run(UUID.randomUUID().toString(), key, world, channel),
                () -> ServerManager.getApplicationContext().getBean(PartyQuestService.class));
    }

    PartyQuestRun(Run run, Supplier<PartyQuestService> service) {
        this.run = run;
        this.service = service;
    }

    /** 相同角色在同一实例重连不扣次。后补成员按当时的配置和服务器日期另行检查。 */
    public synchronized Denial enter(List<Member> members) {
        if (members.isEmpty()) return unavailable();
        Map<Integer, Member> joining = new LinkedHashMap<>();
        for (Member member : members) {
            if (member.id() <= 0) return unavailable();
            if (!admitted.containsKey(member.id())) joining.putIfAbsent(member.id(), member);
        }
        if (joining.isEmpty()) return null;
        if (cleared) return unavailable();
        try {
            Denial denial = service.get().enterRun(run, List.copyOf(joining.values()));
            if (denial != null) return denial;
        } catch (RuntimeException failure) {
            report("ENTER", failure);
            return unavailable();
        }
        if (admitted.isEmpty()) started = System.nanoTime();
        admitted.putAll(joining);
        return null;
    }

    private static Denial unavailable() {
        return new Denial("PartyQuest.unavailable", "");
    }

    /** ENTER 是整队获准的扣次点。实际登记成功后才加入本场的通关名单。 */
    public synchronized void registered(int characterId) {
        Member member = admitted.get(characterId);
        if (!cleared && member != null) registered.putIfAbsent(characterId, member);
    }

    public synchronized boolean hasRegistrations() {
        return !registered.isEmpty();
    }

    /** 仅第一次清关触发原游戏结算。成功登记后掉线或离开的成员仍在本次名单中。 */
    public synchronized boolean complete() {
        if (cleared || registered.isEmpty()) return false;
        cleared = true;
        long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        persistCompletion(List.copyOf(registered.values()), duration, 0);
        return true;
    }

    // 仅补写统计，不重放奖励、脚本或传送。数据库唯一键处理提交结果不明的重试。
    private void persistCompletion(List<Member> roster, long duration, int attempt) {
        try {
            service.get().completeRun(run, roster, duration);
        } catch (RuntimeException failure) {
            report("COMPLETE", failure);
            if (attempt < 2) {
                try {
                    TimerManager.getInstance().schedule(() -> persistCompletion(roster, duration, attempt + 1),
                            1000L << attempt);
                } catch (RuntimeException stopped) {
                    report("RETRY", stopped);
                }
            }
        }
    }

    private void report(String action, RuntimeException error) {
        log.warn(I18nUtil.getLogMessage("PartyQuest.error", run.key(), run.id(), action, error.getClass().getName()));
    }
}
