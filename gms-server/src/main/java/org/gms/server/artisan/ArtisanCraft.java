package org.gms.server.artisan;

import com.alibaba.fastjson2.JSON;
import java.util.Arrays;
import java.util.function.IntSupplier;
import static org.gms.server.artisan.ArtisanLedger.*;

/** 绑定工坊生产。账号共享原料、匠籍和图纸学习，主手工序按角色保存。 */
final class ArtisanCraft {
    static final int GATHER=0, ORE=1, HERB=2, SUN=3, MOON=4, DARK=5, STEEL=6, BOTTLE=7,
            POLISH=8, HP=9, MP=10, GEM=11, CRYSTAL=12, XP=13, SAGE=14, BRAVE=15,
            BADGES=16, REV=17, COUNT=18;
    // 目标星逐级概率、最多尝试、单次星之石、万工费。失败保留星级，末次免抽。
    static final int[][] STARS={{100,1,1,5},{90,2,1,10},{80,2,1,15},{70,3,1,20},{60,3,2,30},
            {50,4,2,40},{40,4,2,55},{32,5,3,70},{25,6,3,90},{18,7,4,120}};
    static final int STAR_LEVEL=0, MISSES=1, SOCKET=2, APPRENTICE=3, RING=4;
    final int[] bag;
    final int[] personal;

    ArtisanCraft(String account,String role) {
        bag=parse(account,COUNT);
        personal=parse(role,5);
        int star=personal[STAR_LEVEL];
        if (star>10 || personal[SOCKET]>16 || personal[APPRENTICE]>1 || personal[RING]>1
                || personal[MISSES]>=(star==10?1:STARS[star][1])) throw new IllegalStateException();
    }

    private static int[] parse(String text,int length) {
        if (text==null) return new int[length];
        int[] a=JSON.parseObject(text,int[].class);
        if (a==null || a.length!=length || Arrays.stream(a).anyMatch(n->n<0 || n>1_000_000))
            throw new IllegalStateException();
        return a;
    }

    String account() { return JSON.toJSONString(bag); }
    String role() { return JSON.toJSONString(personal); }
    void add(int index,int n) { bag[index]=Math.min(1_000_000,bag[index]+n); }

    /** 试作阶段以交单带回的矿包和药草包代替原地图多色采集物。物品均不进可交易背包。 */
    enum Recipe {
        MINE(0,0,GATHER,1,ORE,12),
        PICK(0,0,GATHER,1,HERB,15),
        STAR_ORE(0,2,ORE,3,SUN,1),
        MOON_ORE(0,2,ORE,3,MOON,1),
        DARK_ORE(0,2,ORE,2,DARK,1),
        CRYSTAL_ORE(0,2,ORE,2,CRYSTAL,1),
        ALCHEMY(30,5,SUN,2,SAGE,1),
        BRAVERY(30,5,MOON,2,BRAVE,1),
        IRON(40,10,SUN,1,STEEL,1,MOON,1,DARK,1),
        GLASS(20,2,SUN,1,BOTTLE,2,MOON,1),
        GRIND(30,5,BOTTLE,1,POLISH,1,HERB,5),
        RED(20,2,HERB,10,HP,10),
        BLUE(20,2,HERB,10,MP,10),
        JEWEL(20,5,CRYSTAL,1,GEM,2,DARK,1),
        RECYCLE(0,0,STEEL,1,ORE,3),
        BUY(0,10,-1,0,ORE,2),
        DRINK_HP(0,0,HP,1,-1,0),
        DRINK_MP(0,0,MP,1,-1,0),
        PENDANT(70,15,SAGE,1,-1,0),
        MASTER_RING(100,100,BRAVE,2,-1,0,STEEL,2,POLISH,2),
        STAR_UP(0,0,-1,0,-1,0),
        SOCKET_UP(20,0,-1,0,-1,0),
        RETURN_PAPER(0,0,-1,0,-1,0),
        RETURN_MATERIAL(0,0,-1,0,-1,0);

        final int energy,fee,out,quantity;
        final int[] costs;
        Recipe(int energy,int fee,int input,int n,int out,int quantity,int... extra) {
            this.energy=energy;
            this.fee=fee;
            this.out=out;
            this.quantity=quantity;
            costs=new int[input<0 ? 0 : 2+extra.length];
            if (input>=0) {
                costs[0]=input;
                costs[1]=n;
                System.arraycopy(extra,0,costs,2,extra.length);
            }
        }
    }

    enum Outcome { OK, MISS, SHORT, CHANGED, LIMIT, WRONG, ERROR, REFRESH }

    Outcome make(ArtisanLedger book,Recipe recipe,int expected,int hunt,boolean weapon,IntSupplier roll) {
        if (expected!=bag[REV]) return Outcome.CHANGED;
        if (bag[REV]>=1_000_000) return Outcome.LIMIT;
        if (recipe==Recipe.PENDANT && personal[APPRENTICE]!=0
                || recipe==Recipe.MASTER_RING && personal[RING]!=0) return Outcome.LIMIT;
        if ((recipe==Recipe.IRON || recipe==Recipe.GRIND || recipe==Recipe.MASTER_RING)
                && bag[XP]<200) return Outcome.SHORT;
        int fee=recipe.fee, energy=recipe.energy, stars=0, seals=recipe==Recipe.MASTER_RING ? 8:0;
        int level=personal[STAR_LEVEL], socket=personal[SOCKET];
        int[] costs=recipe.costs;
        if (recipe==Recipe.STAR_UP || recipe==Recipe.SOCKET_UP) {
            if (!weapon) return Outcome.WRONG;
            if (recipe==Recipe.STAR_UP) {
                if (level>=10) return Outcome.LIMIT;
                stars=STARS[level][2];
                fee=STARS[level][3];
            } else {
                if (socket>=16) return Outcome.LIMIT;
                if (book.tier()!=6) return Outcome.SHORT;
                costs=new int[]{GEM,1+socket/4,CRYSTAL,1+socket/2};
                fee=5*(1+socket/4);
            }
        }
        if (recipe.out>=0 && bag[recipe.out]>1_000_000-recipe.quantity) return Outcome.LIMIT;
        for (int i=0;i<costs.length;i+=2)
            if (bag[costs[i]]<costs[i+1]) return Outcome.SHORT;
        if (!book.canSpend(energy,fee,stars,seals)) return Outcome.SHORT;
        if (recipe==Recipe.RETURN_PAPER || recipe==Recipe.RETURN_MATERIAL) {
            if (hunt<0 || hunt>=Hunt.values().length) return Outcome.WRONG;
            if (!book.recycle(Hunt.values()[hunt],recipe==Recipe.RETURN_PAPER)) return Outcome.SHORT;
        }
        for (int i=0;i<costs.length;i+=2) bag[costs[i]]-=costs[i+1];
        if (recipe.out>=0) add(recipe.out,recipe.quantity);
        book.spend(energy,fee,stars,seals);
        bag[REV]++;
        switch (recipe) {
            case STAR_UP -> {
                if (++personal[MISSES]<STARS[level][1] && roll.getAsInt()>=STARS[level][0]) return Outcome.MISS;
                personal[STAR_LEVEL]++;
                personal[MISSES]=0;
            }
            case PENDANT -> personal[APPRENTICE]=1;
            case MASTER_RING -> personal[RING]=1;
            case SOCKET_UP -> personal[SOCKET]++;
            default -> { }
        }
        return Outcome.OK;
    }
}
