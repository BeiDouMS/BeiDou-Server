package org.gms.dao.mapper;

import lombok.Getter;
import lombok.Setter;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface MtsSearchMapper {
    record Filter(int tab, int type, String seller, String itemIds, long offset) {}

    List<Listing> search(Filter filter);
    int count(Filter filter);

    static int pages(int count) {
        return Math.ceilDiv(count, 16);
    }

    @Getter
    @Setter
    class Listing {
        private int type;
        private int itemId;
        private int quantity;
        private String owner;
        private int price;
        private int id;
        private int seller;
        private String sellerName;
        private String sellEnds;
        private int position;
        private int acc;
        private int avoid;
        private int dex;
        private int hands;
        private int hp;
        private int intStat;
        private int jump;
        private int vicious;
        private int luk;
        private int matk;
        private int mdef;
        private int mp;
        private int speed;
        private int str;
        private int watk;
        private int wdef;
        private int upgradeSlots;
        private int level;
        private byte itemLevel;
        private int itemExp;
        private int ringId;
        private int flag;
        private long expiration;
        private String giftFrom;
    }
}
