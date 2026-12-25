package org.gms.client.processor.stat;

/**
 * 083 双刀与龙神的技能兼容规则。职业树、十个存档槽和四转封包标记均保持原样。
 */
public final class JobSkillRules {
    // 2200 / 2210..2218。旧端空页借用前一张已有技能的书，尚未开放的段不提前使用。
    private static final int[] LEGACY_BOOKS = {0, 0, 2, 2, 2, 5, 5, 5, 8, 8};

    private JobSkillRules() {}

    static int learningLimit(int skillId, boolean fourthJob, int maxLevel, int mastery) {
        // 432 是二转。isFourthJob() 同时决定登录包字段，不能为学习规则改动它。
        return fourthJob && skillId / 10000 != 432 ? mastery : maxLevel;
    }

    private static int lastBook(int jobId) {
        if (jobId == 2001 || jobId == 2200) return 0;
        return jobId >= 2210 && jobId <= 2218 ? jobId - 2209 : -1;
    }

    private static int displaySlot(int source, boolean nativePages) {
        return nativePages ? source : LEGACY_BOOKS[source];
    }

    public static int[] visibleBooks(int jobId, int[] saved) {
        return visibleBooks(jobId, saved, Boolean.getBoolean("xy083.evan.nativePages"));
    }

    static int[] visibleBooks(int jobId, int[] saved, boolean nativePages) {
        int last = lastBook(jobId);
        if (last < 0) return saved;
        int[] visible = new int[saved.length];
        for (int i = 0; i <= last && i < saved.length; i++) {
            if (saved[i] <= 0) continue;
            int slot = displaySlot(i, nativePages);
            // 客户端按无符号 byte 接收。只截显示，不丢原账；消费后下一包自动补显。
            visible[slot] = (int) Math.min(255L, (long) visible[slot] + saved[i]);
        }
        return visible;
    }

    static int debitBook(int jobId, int skillBook, int[] saved) {
        return debitBook(jobId, skillBook, saved, Boolean.getBoolean("xy083.evan.nativePages"));
    }

    static int debitBook(int jobId, int skillBook, int[] saved, boolean nativePages) {
        if (skillBook < 0 || skillBook >= saved.length) return -1;
        int last = lastBook(jobId);
        if (last < 0) return saved[skillBook] > 0 ? skillBook : -1;
        // 某个真实槽只属于一个可见页。不得用空页 ID 或未来职业绕过页面限制。
        for (int i = 0; i <= last && i < saved.length; i++) {
            if (displaySlot(i, nativePages) == skillBook && saved[i] > 0) return i;
        }
        return -1;
    }
}
