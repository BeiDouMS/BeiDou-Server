package org.gms.client.command.commands.gm3;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.command.Command;
import org.gms.server.mobvac.MobVacGlobalConfig;
import org.gms.server.mobvac.MobVacManager;
import org.gms.server.mobvac.MobVacSession;

import java.util.List;

/**
 * GM 快捷吸怪运维指令：{@code !mobvac status | stop | stopall | on | off}。
 */
public class MobVacCommand extends Command {
    {
        setDescription("聚灵磁珠（吸怪）运维指令：!mobvac status|stop|stopall|on|off");
    }

    @Override
    public void execute(Client c, String[] params) {
        Character player = c.getPlayer();
        if (params.length < 1 || "status".equalsIgnoreCase(params[0])) {
            MobVacGlobalConfig cfg = MobVacManager.getGlobalConfig();
            List<MobVacSession> list = MobVacManager.listActiveSessions();
            player.yellowMessage("[聚灵磁珠] 总开关=" + cfg.isGlobalEnabled()
                    + " 模式=" + cfg.getAccessMode()
                    + " 单次时长=" + (cfg.getGlobalDurationMinutes() == 0 ? "不限时" : cfg.getGlobalDurationMinutes() + "分")
                    + " 反外挂=" + cfg.isAnticheatEnabled() + "(" + cfg.getAnticheatAction() + ")"
                    + " 当前活跃地图=" + list.size());
            for (MobVacSession s : list) {
                player.dropMessage(6, "  CH" + s.getChannelId() + " map=" + s.getMapId()
                        + "(" + s.getMapName() + ") owner=" + s.getOwnerName()
                        + " anchor=(" + s.getAnchorX() + "," + s.getAnchorY() + ") src=" + s.getPolicySource());
            }
            return;
        }
        String sub = params[0].toLowerCase();
        switch (sub) {
            case "stop" -> {
                boolean closed = MobVacManager.forceCloseMap(
                        player.getWorld(), c.getChannel(), player.getMapId(), "GM:" + player.getName());
                player.yellowMessage(closed ? "[聚灵磁珠] 已强制关闭当前地图吸怪。" : "[聚灵磁珠] 当前地图未开启吸怪。");
            }
            case "stopall" -> {
                int count = MobVacManager.forceCloseAll("GM:" + player.getName());
                player.yellowMessage("[聚灵磁珠] 已一键熔断关闭全服 " + count + " 张吸怪地图。");
            }
            case "on", "off" -> {
                MobVacGlobalConfig next = MobVacManager.getGlobalConfig().sanitized();
                next.setGlobalEnabled("on".equals(sub));
                MobVacManager.updateGlobalConfig(next, "GM:" + player.getName());
                player.yellowMessage("[聚灵磁珠] 全局总开关已切换为：" + ("on".equals(sub) ? "开启" : "关闭（已熔断全服在线吸怪）"));
            }
            default -> player.yellowMessage("用法：!mobvac status | stop | stopall | on | off");
        }
    }
}
