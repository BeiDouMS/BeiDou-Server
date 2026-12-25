package org.gms.portal.commerce;

import lombok.RequiredArgsConstructor;
import org.gms.dao.entity.CharacterSponsorDO;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.service.SponsorService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static org.gms.portal.commerce.Commerce.check;
import static org.gms.portal.commerce.CommerceDelivery.MONTH_CARD;
import static org.gms.portal.commerce.CommerceDelivery.extensionNumber;
import static org.gms.portal.commerce.CommerceDelivery.renew;

/** 旧月卡 NPC 专用。只写赞助和扩展表，在线背包、点券及金币均不在这里变更。 */
@Service
@RequiredArgsConstructor
public class CommerceMembership {
    private static final int PRICE = 188;
    private static final int DAYS = 30;
    private final CommerceGameMapper game;
    private final SponsorService sponsor;

    /** 旧菜单快照失效时拒绝再次扣费，要求重新打开对话。 */
    @Transactional(rollbackFor = Exception.class)
    public boolean purchase(int owner, int cid, String expectedUntil) {
        check(owner > 0 && cid > 0 && game.lockCharacter(owner, cid) != null, "owner");
        game.ensureSponsor(cid);
        CharacterSponsorDO wallet = game.lockSponsor(cid);
        int before = wallet.getSpendableSponsor();
        long current = extensionNumber(game.lockExtension(cid, 21, MONTH_CARD));
        if (before < PRICE || current != extensionNumber(expectedUntil)) return false;
        long until = renew(current, System.currentTimeMillis(), DAYS);
        sponsor.spend(cid, PRICE);
        check(game.lockSponsor(cid).getSpendableSponsor() == before - PRICE, "failed");
        game.extension(cid, 21, MONTH_CARD, Long.toString(until));
        check(game.sponsorAudit(owner, cid, "CARD_BUY", -PRICE, "NPC:" + until, "PLAYER:" + owner) == 1, "failed");
        return true;
    }
}
