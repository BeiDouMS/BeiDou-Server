package org.gms.client.command.commands.gm0;

import org.gms.client.Client;
import org.gms.service.VCoreRune;
import org.gms.net.server.channel.handlers.SoulRequest;
import org.gms.client.command.Command;
import org.gms.scripting.npc.NPCScriptManager;
import org.gms.server.artisan.ArtisanWorkshop;
import org.gms.util.I18nUtil;

/** 使用现有对话协议，远程入口不会改变地图、解除死亡或带人离开战斗。 */
public final class ArtisanCommand extends Command {
    public ArtisanCommand() {
        setDescription(I18nUtil.getMessage("Artisan.command"));
    }
    @Override
    public void execute(Client c, String[] params) {
        var chr=c.getPlayer();
        if (chr==null) return;
        if (params != null && params.length > 0) {
            if ("rune".equalsIgnoreCase(params[0])) {
                VCoreRune.command(chr, params);
                return;
            }
            if ("soul".equalsIgnoreCase(params[0])) {
                // CommandsExecutor already owns the client's operation lock.
                if (!chr.isAlive() || c.getCM() != null) return;
                if (params.length == 1) chr.soulActive().use(chr);
                SoulRequest.status(chr);
                return;
            }
        }
        if (!ArtisanWorkshop.enabled() || !chr.isAlive() || chr.getEventInstance()!=null || c.getCM()!=null
                || chr.isChangingMaps() || chr.getTrade()!=null || !chr.isLoggedInWorld()) {
            chr.dropMessage(5,I18nUtil.getMessage("Artisan.busy"));
            return;
        }
        if (params != null && params.length > 0 && "boss".equalsIgnoreCase(params[0])) {
            if (!NPCScriptManager.getInstance().start(c,9031000,"9031006",chr)) {
                chr.dropMessage(5,I18nUtil.getMessage("Artisan.busy"));
            }
            return;
        }
        if (params != null && params.length > 0 && "element".equalsIgnoreCase(params[0])) {
            NPCScriptManager.getInstance().start(c,9031000,"xy083_element",chr);
            return;
        }
        NPCScriptManager.getInstance().start(c,9031000,"9031000",chr);
    }
}
