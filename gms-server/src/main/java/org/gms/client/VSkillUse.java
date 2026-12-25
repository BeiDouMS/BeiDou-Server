package org.gms.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/**
 * 282 五转的使用等级。只查询人物实际等级（已含 V 矩阵加成），不把隐藏形态写回技能栏。
 * 父子关系取自 TMS282.5 随附的 Tms282HiddenSkillParents 和 hidden-skill-parents.tsv。
 * 动画、psdSkill 和触发列表可能跨职业引用，不单独授予施放权限。
 */
public final class VSkillUse {
    private static final String RESOURCE = "/vskill282/hidden-parents.tsv";

    private VSkillUse() {
    }

    public static boolean isFifthJob(int id) {
        return id >= 400000000 && id < 400060000;
    }

    /** 未加载、没有效果等级、未拥有或职业不符均返回 0。其他转职走原有等级。 */
    public static int level(Character player, Skill skill) {
        if (skill == null) {
            return 0;
        }
        if (!isFifthJob(skill.getId())) {
            return player.getSkillLevel(skill);
        }
        return resolve(skill.getId(), skill.getMaxLevel(), player.getJob().getId(), player::getSkillLevel);
    }

    static int resolve(int id, int maxLevel, int job, IntUnaryOperator learned) {
        if (maxLevel < 1 || !isFifthJob(id)) {
            return 0;
        }
        // Tms282VMatrixEffects.source：只有服务器触发的特殊核心可以产生这些效果。
        switch (id) {
            case 400007002, 400007003, 400007005, 400007006, 400007007, 400007008,
                    400007010, 400007011, 400007013, 400007014, 400007015, 400007016, 400007017,
                    400007102, 400007103, 400007104, 400007106, 400007107 -> {
                return 0;
            }
        }
        int[] parents = Hidden.PARENTS.get(id);
        if (parents == null) {
            return Math.clamp(learned.applyAsInt(id), 0, maxLevel);
        }
        // 这五种形态即使有历史独立技能记录，也必须具备本职业及源技能。
        boolean permitted = switch (id) {
            case 400040006 -> job >= 430 && job <= 434;
            case 400041092 -> job == 3002 || job == 3600 || (job >= 3610 && job <= 3612);
            case 400001047 -> family(job, 6000, 6100) || family(job, 6001, 6500)
                    || family(job, 6002, 6400) || family(job, 6003, 6300);
            case 400001048 -> family(job, 15000, 15200) || family(job, 15001, 15500)
                    || family(job, 15002, 15100) || family(job, 15003, 15400);
            case 400001049 -> family(job, 16000, 16400) || family(job, 16001, 16200)
                    || family(job, 16002, 16100);
            default -> true;
        };
        if (!permitted || ((id == 400001047 || id == 400001048 || id == 400001049)
                && learned.applyAsInt(400001046) <= 0)) {
            return 0;
        }
        // 修罗起手和灭世雷射安装形态始终使用按键母技的等级。
        int own = (id == 400040006 || id == 400041092) ? 0 : learned.applyAsInt(id);
        if (own > 0) {
            return Math.min(maxLevel, own);
        }
        for (int parent : parents) {
            int level = learned.applyAsInt(parent);
            if (level > 0) {
                return Math.min(maxLevel, level);
            }
        }
        return 0;
    }

    private static boolean family(int job, int beginner, int first) {
        return job == beginner || job == first || (job >= first + 10 && job <= first + 12);
    }

    // 普通技能加载不触发资源读取，只有五转第一次施放时加载一次。
    private static final class Hidden {
        private static final Map<Integer, int[]> PARENTS = load();

        private static Map<Integer, int[]> load() {
            var file = VSkillUse.class.getResourceAsStream(RESOURCE);
            if (file == null) {
                throw new IllegalStateException("Missing " + RESOURCE);
            }
            Map<Integer, int[]> table = new HashMap<>();
            try (var reader = new BufferedReader(new InputStreamReader(file, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    String[] pair = line.split("\t", -1);
                    int child = Integer.parseInt(pair[0]);
                    if (pair.length != 2 || !isFifthJob(child) || table.containsKey(child)) {
                        throw new IllegalStateException("Invalid V skill row " + line);
                    }
                    String[] ids = pair[1].split(",", -1);
                    int[] parents = new int[ids.length];
                    for (int i = 0; i < ids.length; i++) {
                        parents[i] = Integer.parseInt(ids[i]);
                        if (parents[i] <= 0 || parents[i] == child) {
                            throw new IllegalStateException("Invalid V skill parent " + line);
                        }
                    }
                    table.put(child, parents);
                }
            } catch (IOException e) {
                throw new IllegalStateException(RESOURCE, e);
            }
            return Map.copyOf(table);
        }
    }
}
