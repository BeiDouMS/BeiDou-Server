package org.gms.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 282 职业排期新增二至九的普通技能书，与客户端 Character/JobBooks282.h 同序。
 * 只描述职业编号和技能命名空间。创角、转职、学习和施放仍须各自校验。
 */
public final class JobBooks282 {
    private JobBooks282() {}

    // 新手、一转、二转、三转、四转。共用新手书不意味着共用一转书。
    private static final List<List<Integer>> ROUTES = List.of(
            List.of(5000, 5100, 5110, 5111, 5112),      // 米哈尔
            List.of(2005, 2500, 2510, 2511, 2512),      // 隐月
            List.of(2003, 2400, 2410, 2411, 2412),      // 幻影
            List.of(2004, 2700, 2710, 2711, 2712),      // 夜光
            List.of(3000, 3200, 3210, 3211, 3212),      // 唤灵斗师
            List.of(3000, 3300, 3310, 3311, 3312),      // 豹弩游侠
            List.of(3000, 3500, 3510, 3511, 3512),      // 机械师
            List.of(3000, 3700, 3710, 3711, 3712),      // 爆破手
            List.of(3001, 3100, 3110, 3111, 3112),      // 恶魔猎手
            List.of(3001, 3101, 3120, 3121, 3122),      // 恶魔复仇者
            List.of(3002, 3600, 3610, 3611, 3612),      // 尖兵
            List.of(6000, 6100, 6110, 6111, 6112),      // 狂龙战士
            List.of(6003, 6300, 6310, 6311, 6312),      // 卡因
            List.of(6002, 6400, 6410, 6411, 6412),      // 卡蒂娜
            List.of(6001, 6500, 6510, 6511, 6512),      // 爆莉萌天使
            List.of(15002, 15100, 15110, 15111, 15112), // 阿黛尔
            List.of(15000, 15200, 15210, 15211, 15212), // 伊利温
            List.of(15003, 15400, 15410, 15411, 15412), // 卡莉
            List.of(15001, 15500, 15510, 15511, 15512), // 亚克
            List.of(14000, 14200, 14210, 14211, 14212), // 超能力者
            List.of(16001, 16200, 16210, 16211, 16212), // 拉拉
            List.of(16000, 16400, 16410, 16411, 16412), // 虎影
            List.of(16002, 16100, 16110, 16111, 16112), // 莲
            List.of(4001, 4100, 4110, 4111, 4112),      // 剑豪
            List.of(4002, 4200, 4210, 4211, 4212),      // 阴阳师
            List.of(17001, 17200, 17210, 17211, 17212), // 琳恩
            List.of(17000, 17500, 17510, 17511, 17512), // 墨玄
            List.of(10000, 10100, 10110, 10111, 10112)  // 神之子
    );

    private static final Map<Integer, List<Integer>> BY_JOB = indexBooks();

    private static Map<Integer, List<Integer>> indexBooks() {
        Map<Integer, List<Integer>> index = new HashMap<>();
        for (var route : ROUTES) {
            for (int stage = 0; stage < route.size(); stage++) {
                int job = route.get(stage);
                var previous = index.putIfAbsent(job, route.subList(0, stage + 1));
                if (previous != null && (stage != 0 || previous.size() != 1)) {
                    throw new IllegalStateException();
                }
            }
        }
        return Map.copyOf(index);
    }

    /** 不可变的完整路线表。共享新手编号的每个分支各占一行。 */
    public static List<List<Integer>> routes() {
        return ROUTES;
    }

    /** 从新手到当前阶段的技能书。其他职业及未知编号返回空表。 */
    public static List<Integer> booksFor(int jobId) {
        return BY_JOB.getOrDefault(jobId, List.of());
    }

    /** 0 为新手，1 至 4 为各转职阶段，-1 表示此目录未收录。 */
    public static int stageOf(int jobId) {
        return booksFor(jobId).size() - 1;
    }

    /** 只检查技能所在书号，不代表模板存在、角色已学习或可释放。 */
    public static boolean matchesSkillBook(int jobId, int skillId) {
        return skillId > 0 && booksFor(jobId).contains(skillId / 10000);
    }
}
