package org.gms.server.maps;

import org.gms.provider.Data;
import org.gms.provider.DataTool;
import org.gms.provider.wz.XMLWZFile;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.Set;
import java.util.stream.Collectors;

/** 显式执行的服务端加载器巡检，正常单测和正式启动均不会触发。输出仅含编号与脚本名。 */
public final class FieldDataSurvey {
    private static String join(Set<?> ids) {
        return ids.stream().map(Object::toString).collect(Collectors.joining("|"));
    }

    public static void main(String[] args) throws Exception {
        var source = new XMLWZFile(Path.of(args[0]));
        var ids = FieldDataResolver.mapIds(source.getRoot());
        int bad = 0, ok = 0;
        try (var out = new PrintWriter(args[1], java.nio.charset.StandardCharsets.UTF_8)) {
            out.println("id,status,spawn,footholds,mobs,npcs,reactors,targets,portalScripts,enterScripts,returnMap,boss");
            for (int id : ids) {
                try {
                    var field = FieldDataResolver.resolve(id, source::getData);
                    var mobs = new TreeSet<Integer>();
                    var npcs = new TreeSet<Integer>();
                    var reactors = new TreeSet<Integer>();
                    var targets = new TreeSet<Integer>();
                    var scripts = new TreeSet<String>();
                    var enter = new TreeSet<String>();
                    boolean spawn = false;
                    for (Data life : FieldDataResolver.children(field.scene(), "life")) {
                        String type = FieldDataResolver.text(life.getChildByPath("type"));
                        int template = DataTool.getInt("id", life, 0);
                        if ("m".equals(type)) mobs.add(template);
                        if ("n".equals(type)) npcs.add(template);
                    }
                    for (Data r : FieldDataResolver.children(field.scene(), "reactor"))
                        reactors.add(DataTool.getInt("id", r, 0));
                    for (Data portal : FieldDataResolver.children(field.scene(), "portal")) {
                        int target = DataTool.getInt("tm", portal, 999999999);
                        if (target >= 0 && target != 999999999) targets.add(target);
                        String script = FieldDataResolver.text(portal.getChildByPath("script"));
                        if (script.matches("[0-9A-Za-z_ .-]+")) scripts.add(script);
                        int type = DataTool.getInt("pt", portal, -1);
                        if (type >= 0 && type <= 1 && target == 999999999) spawn = true;
                    }
                    for (String key : new String[]{"onUserEnter", "onFirstUserEnter"}) {
                        String name = FieldDataResolver.text(field.info().getChildByPath(key));
                        if (name.matches("[0-9A-Za-z_ .-]+")) enter.add(name);
                    }
                    out.printf("%d,OK,%b,%b,%s,%s,%s,%s,%s,%s,%d,%d%n", id, spawn,
                            field.scene().getChildByPath("foothold") != null,
                            join(mobs), join(npcs), join(reactors), join(targets), join(scripts), join(enter),
                            DataTool.getInt("returnMap",field.info(),999999999), DataTool.getInt("boss",field.info(),0));
                    if (++ok % 1000 == 0) {
                        out.flush();
                        System.out.println("mapped " + ok);
                    }
                } catch (RuntimeException e) {
                    out.println(id + "," + e.getClass().getSimpleName());
                    bad++;
                }
            }
        }
        System.out.printf("total=%d loaded=%d rejected=%d%n", ids.size(), ok, bad);
    }
}
