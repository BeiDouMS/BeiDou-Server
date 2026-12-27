package org.gms.provider.wz;

import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.gms.util.RuntimePaths;

import java.nio.file.Files;
import java.nio.file.Path;

public enum WZFiles {
    QUEST("Quest"),
    ETC("Etc"),
    ITEM("Item"),
    CHARACTER("Character"),
    STRING("String"),
    LIST("List"),
    MOB("Mob"),
    MAP("Map"),
    NPC("Npc"),
    REACTOR("Reactor"),
    SKILL("Skill"),
    SOUND("Sound"),
    UI("UI");

    private final String fileName;
    public static final String DIRECTORY = "wz";

    WZFiles(String name) {
        this.fileName = name + ".wz";
    }

    public Path getFile() {
        Path langPath = getLanguageFile();

        // 兼容旧调用：语言目录存在时优先使用，否则使用原始 WZ。
        return Files.exists(langPath) ? langPath : getBaseFile();
    }

    public Path getBaseFile() {
        return RuntimePaths.getWzHome().resolve(fileName);
    }

    public Path getLanguageFile() {
        // 无 Spring 上下文（纯公式单测/离线工具）时回退基础 WZ 目录，不阻断 wz 数据读取。
        if (ServerManager.getApplicationContext() == null) {
            return getBaseFile();
        }
        ServiceProperty serviceProperty = ServerManager.getApplicationContext().getBean(ServiceProperty.class);
        return RuntimePaths.getWzHome(serviceProperty.getLanguage()).resolve(fileName);
    }

    public String getFilePath() {
        return getFile().toString();
    }
}
