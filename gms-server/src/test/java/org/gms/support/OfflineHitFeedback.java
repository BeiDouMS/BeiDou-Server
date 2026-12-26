package org.gms.support;

import org.gms.client.Character;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.maps.MapleMap;

import java.util.function.LongConsumer;

import static org.mockito.Mockito.*;

/** 让旧有模拟地图沿用各自设定的命中结果，真实地图的发包顺序另由多人测试覆盖。 */
public final class OfflineHitFeedback {
    private OfflineHitFeedback() {}

    public static void install(MapleMap map) {
        doAnswer(call -> {
            Character owner = call.getArgument(0);
            Monster target = call.getArgument(1);
            long amount = call.getArgument(2);
            MonsterHit result = map.hitMonster(owner, target, amount);
            if (result.damage() > 0) call.<LongConsumer>getArgument(3).accept(result.damage());
            return result;
        }).when(map).hitMonsterWithFeedback(any(), any(), anyLong(), any());
    }
}
