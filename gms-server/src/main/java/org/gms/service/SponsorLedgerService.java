package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.dao.entity.SponsorLedgerDO;
import org.gms.dao.mapper.SponsorLedgerMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 赞助流水：每笔充值记录账号ID+角色ID+时间，支持日/周/月/季/年聚合。
 */
@Service
@Slf4j
@AllArgsConstructor
public class SponsorLedgerService {
    private final SponsorLedgerMapper ledgerMapper;

    /** 记一笔赞助流水（账号/角色双ID） */
    public void record(Character chr, int amount, int balanceAfter, String source, String refId) {
        SponsorLedgerDO row = SponsorLedgerDO.builder()
                .accountId(chr.getAccountId())
                .accountName(chr.getClient() != null && chr.getClient().getAccountName() != null ? chr.getClient().getAccountName() : "")
                .characterId(chr.getId())
                .characterName(chr.getName())
                .amount(amount)
                .balanceAfter(balanceAfter)
                .source(source == null ? "" : source)
                .refId(refId == null ? "" : refId)
                .createTime(new Date())
                .build();
        ledgerMapper.insert(row);
        log.info("赞助流水 账号={} 角色={} 金额={} 来源={}", row.getAccountId(), row.getCharacterId(), amount, source);
    }

    /** 按账号查流水 */
    public List<SponsorLedgerDO> byAccount(int accountId) {
        return ledgerMapper.selectListByQuery(QueryWrapper.create()
                .where(RequiredFilter.eq("account_id", accountId)).orderBy("create_time", false));
    }

    /** 按角色查流水 */
    public List<SponsorLedgerDO> byCharacter(int characterId) {
        return ledgerMapper.selectListByQuery(QueryWrapper.create()
                .where(RequiredFilter.eq("character_id", characterId)).orderBy("create_time", false));
    }

    /**
     * 时段汇总：period = day/week/month/quarter/year/all
     * 返回 {@code {"period":..,"total":..,"count":..,"rows":[...]}}
     */
    public Map<String, Object> summary(int accountId, Integer characterId, String period) {
        List<SponsorLedgerDO> rows = characterId != null && characterId > 0
                ? byCharacter(characterId) : byAccount(accountId);
        Date now = new Date();
        Calendar cal = Calendar.getInstance();
        cal.setTime(now);
        final Date floor = periodFloor(cal, period);
        int total = 0, count = 0;
        List<SponsorLedgerDO> filtered = new ArrayList<>();
        for (SponsorLedgerDO r : rows) {
            if (floor == null || (r.getCreateTime() != null && !r.getCreateTime().before(floor))) {
                total += r.getAmount() == null ? 0 : r.getAmount();
                count++;
                filtered.add(r);
            }
        }
        Map<String, Object> out = new HashMap<>();
        out.put("period", period);
        out.put("total", total);
        out.put("count", count);
        out.put("rows", filtered);
        return out;
    }

    private Date periodFloor(Calendar cal, String period) {
        Calendar c = (Calendar) cal.clone();
        if ("day".equalsIgnoreCase(period)) {
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        } else if ("week".equalsIgnoreCase(period)) {
            c.set(Calendar.DAY_OF_WEEK, c.getFirstDayOfWeek());
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        } else if ("month".equalsIgnoreCase(period)) {
            c.set(Calendar.DAY_OF_MONTH, 1);
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        } else if ("quarter".equalsIgnoreCase(period)) {
            int m = c.get(Calendar.MONTH);
            c.set(Calendar.MONTH, m - m % 3);
            c.set(Calendar.DAY_OF_MONTH, 1);
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        } else if ("year".equalsIgnoreCase(period)) {
            c.set(Calendar.DAY_OF_YEAR, 1);
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        } else {
            return null; // all
        }
        return c.getTime();
    }

    /** 账号列表（有赞助流水的账号） */
    public List<Map<String, Object>> accountSummary() {
        List<SponsorLedgerDO> all = ledgerMapper.selectAll();
        Map<Integer, Map<String, Object>> acc = new LinkedHashMap<>();
        for (SponsorLedgerDO r : all) {
            Map<String, Object> m = acc.computeIfAbsent(r.getAccountId(), k -> {
                Map<String, Object> x = new HashMap<>();
                x.put("accountId", k);
                x.put("accountName", r.getAccountName());
                x.put("total", 0);
                x.put("characters", new LinkedHashMap<Integer, Map<String, Object>>());
                return x;
            });
            m.put("total", (Integer) m.get("total") + (r.getAmount() == null ? 0 : r.getAmount()));
            @SuppressWarnings("unchecked")
            Map<Integer, Map<String, Object>> chars = (Map<Integer, Map<String, Object>>) m.get("characters");
            Map<String, Object> cm = chars.computeIfAbsent(r.getCharacterId(), k -> {
                Map<String, Object> x = new HashMap<>();
                x.put("characterId", k);
                x.put("characterName", r.getCharacterName());
                x.put("total", 0);
                return x;
            });
            cm.put("total", (Integer) cm.get("total") + (r.getAmount() == null ? 0 : r.getAmount()));
        }
        return new ArrayList<>(acc.values());
    }
}
