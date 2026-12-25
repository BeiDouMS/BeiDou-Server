package org.gms.service;

import org.gms.dao.RequiredFilter;
import lombok.AllArgsConstructor;
import org.gms.client.Character;
import org.gms.dao.entity.SponsorAuditDO;
import org.gms.dao.mapper.SponsorAuditMapper;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * 赞助/CDK 统一审计：每条记录必带账号ID + 角色ID。
 */
@Service
@AllArgsConstructor
public class SponsorAuditService {
    private final SponsorAuditMapper auditMapper;

    public void log(Character chr, String action, int amount, String detail, String operator, String ip, boolean success, String failReason) {
        SponsorAuditDO row = SponsorAuditDO.builder()
                .accountId(chr == null ? 0 : chr.getAccountId())
                .accountName(chr == null || chr.getClient() == null || chr.getClient().getAccountName() == null ? "" : chr.getClient().getAccountName())
                .characterId(chr == null ? 0 : chr.getId())
                .characterName(chr == null || chr.getName() == null ? "" : chr.getName())
                .action(action)
                .amount(amount)
                .detail(detail)
                .operator(operator == null ? "" : operator)
                .ip(ip == null ? "" : ip)
                .result(success ? 1 : 0)
                .failReason(failReason == null ? "" : failReason)
                .createTime(new Date())
                .build();
        auditMapper.insert(row);
    }

    public java.util.List<SponsorAuditDO> list(Integer accountId, Integer characterId, String action) {
        com.mybatisflex.core.query.QueryWrapper q = com.mybatisflex.core.query.QueryWrapper.create();
        if (accountId != null && accountId > 0) q.where(RequiredFilter.eq("account_id", accountId));
        if (characterId != null && characterId > 0) q.and(RequiredFilter.eq("character_id", characterId));
        if (action != null && !action.isEmpty()) q.and(RequiredFilter.eq("action", action));
        return auditMapper.selectListByQuery(q.orderBy("create_time", false));
    }
}
