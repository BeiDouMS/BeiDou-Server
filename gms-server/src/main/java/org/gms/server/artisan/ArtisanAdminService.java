package org.gms.server.artisan;

import lombok.RequiredArgsConstructor;
import org.gms.dao.entity.CharactersDO;
import org.gms.dao.mapper.CharactersMapper;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.gms.server.artisan.ArtisanLedger.*;

/** 管理页面只读规则及库存。补发入口不接受客户端传来的账号、物资数量或抽取结果。 */
@Service
@RequiredArgsConstructor
public class ArtisanAdminService {
    private final CharactersMapper characters;
    private final ArtisanStore store;
    private final ArtisanPayouts payouts;

    private static String label(Hunt h) {
        return I18nUtil.getMessage("Artisan.boss."+h.name());
    }

    public Map<String,Object> rules() {
        List<Map<String,Object>> bosses=new ArrayList<>(), forge=new ArrayList<>(), weapon=new ArrayList<>();
        for (var h:Hunt.values()) {
            bosses.add(Map.of("id",h.name(),"name",label(h),"chance",h.chance,"pity",h.pity,"family",h.family));
        }
        for (int i=0;i<D.length;i++) {
            int[] f=D[i];
            forge.add(Map.of("tier",i+1,"tickets",f[0],"leaves",f[1],"credit",f[2]));
        }
        for (int i=0;i<W.length;i++) {
            int[] w=W[i];
            weapon.add(Map.of("step",i+1,"level",w[0],"upgrade",w[1],"forge",w[2],
                    "seal",w[3],"credit",w[4],"energy",w[5],"permille",w[6]));
        }
        return Map.of("enabled",ArtisanWorkshop.enabled(),"dailyLimit",2,"weeklyLimit",10,"boxes",5,
                "contracts",2,"reset","04:00 Asia/Shanghai (MON)","bosses",bosses,"forge",forge,"weapon",weapon);
    }

    private CharactersDO character(int id) {
        if (id<=0) throw new IllegalArgumentException();
        var row=characters.selectOneById(id);
        if (row==null || row.getAccountid()==null || row.getAccountid()<=0 || row.getId()!=id)
            throw new IllegalArgumentException();
        return row;
    }

    public Map<String,Object> snapshot(int characterId) {
        var player=character(characterId);
        int account=player.getAccountid();
        synchronized (ArtisanWorkshop.lock(account)) {
            var s=store.load(account,characterId,Instant.now());
            var data=new HashMap<String,Object>();
            data.put("characterId",characterId);
            data.put("accountId",account);
            data.put("name",player.getName());
            data.put("tier",s.tier());
            data.put("step",s.step());
            data.put("contracts",s.contracts());
            data.put("target",s.get(TARGET)==0?"":Hunt.values()[s.get(TARGET)-1].name());
            data.put("daily",s.get(DAILY));
            data.put("weekly",s.get(WEEKLY));
            data.put("boxes",s.get(BOXES));
            data.put("energy",s.get(ENERGY));
            data.put("tickets",s.get(TICKETS));
            data.put("leaves",s.get(LEAVES));
            data.put("credit",s.get(CREDIT));
            data.put("upgrade",s.get(UPGRADE));
            data.put("forge",s.get(FORGE));
            data.put("seal",s.get(SEAL));
            data.put("star",s.get(STAR));
            var bosses=new ArrayList<Map<String,Object>>();
            for (var h:Hunt.values()) {
                bosses.add(Map.of("id",h.name(),"name",label(h),"miss",s.miss(h),"material",s.material(h),
                        "papers",s.papers(h),"learned",s.learned(h),"locked",s.locked(h),
                        "today",(s.get(DAILY_BOSSES)&(1<<h.ordinal()))!=0));
            }
            data.put("bosses",bosses);
            return data;
        }
    }

    public List<Map<String,Object>> audit(int characterId,int limit) {
        return payouts.audit(character(characterId).getAccountid(),characterId,limit);
    }

    public Map<String,Object> retry(String settlementId,int operatorId,String reason) {
        return payouts.retry(settlementId,operatorId,reason).view();
    }

    /** 与长期回归使用同一份实际账本，满级、两单每天、每周两份合同。 */
    public Map<String,Object> simulate(int days,boolean party) {
        if (days<1 || days>5) throw new IllegalArgumentException();
        Instant monday=Instant.parse("2026-01-04T20:00:00Z");
        var s=read(null,null,monday);
        int[] d=new int[D.length], w=new int[W.length];
        for (int week=1;week<=300 && (s.step()<w.length || s.tier()<d.length);week++) {
            for (int day=0;day<days;day++) {
                s=read(s.account(),s.role(),monday.plus((week-1)*7L+day, ChronoUnit.DAYS));
                s.fieldDuty();
                s.fieldDuty();
                if (day==0) {
                    if (party) {
                        for (Hunt h:new Hunt[]{Hunt.H04,Hunt.values()[1+(week-1)%4]}) {
                            s.select(h);
                            if (s.clear(h,()->99)==Result.PAPER && !s.learned(h)) s.learn(h);
                        }
                    } else {
                        s.supply();
                        s.supply();
                    }
                }
                while (s.forge(s.tier(),true)==Result.FORGED) d[s.tier()-1]=week;
                while (s.advance(s.step(),200,true)==Result.ATTUNED) w[s.step()-1]=week;
            }
        }
        return Map.of("days",days,"party",party,"weeksD",d,"weeksW",w);
    }
}
