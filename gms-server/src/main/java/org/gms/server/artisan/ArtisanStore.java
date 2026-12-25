package org.gms.server.artisan;

import org.gms.constants.string.ExtendType;
import org.gms.dao.mapper.ArtisanValueMapper;
import org.gms.dao.mapper.CharactersMapper;
import org.gms.server.artisan.ArtisanPayouts.Receipt;
import org.gms.server.artisan.ArtisanPayouts.Ticket;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.function.Consumer;

/** 复用现有按账号和角色区分的扩展值，不依赖凌晨清理任务。外层账号锁在事务提交后才释放。 */
@Service
public class ArtisanStore {
    private static final String KEY = "xy083.artisan.v1";
    private static final String CRAFT = "xy083.craft.v1";

    static final class InvalidTicket extends IllegalStateException { }

    private final CharactersMapper characters;
    private final ArtisanValueMapper values;

    @Autowired
    public ArtisanStore(CharactersMapper characters,ArtisanValueMapper values) {
        this.characters=characters;
        this.values=values;
    }

    /** 锁由外层账号队列持有。库存、日周次数和唯一回执必须一起提交。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class, timeout = 5)
    public Receipt settle(Ticket ticket, int operator, String reason) {
        int account=ticket.accountId();
        String owner=String.valueOf(account);
        String type=ExtendType.ACCOUNT_EXTEND.getType();
        String key="xy083.award."+ticket.settlementId();
        var prior=values.get(owner,type,key);
        if (prior!=null) return Receipt.decode(prior);
        var role=characters.selectOneById(ticket.characterId());
        if (role==null || role.getAccountid()==null || role.getAccountid()!=account)
            throw new InvalidTicket();
        // 只有原结算日期已经被持久化的后续库存跨过时才隔离，正常跨日恢复按原时间依次重放。
        var time=Instant.parse(ticket.createdAt());
        if (ArtisanLedger.alreadyAdvanced(read(account,ExtendType.ACCOUNT_EXTEND,KEY),time))
            throw new InvalidTicket();
        Receipt[] receipt=new Receipt[1];
        var hunt=ArtisanLedger.Hunt.valueOf(ticket.boss());
        change(account,ticket.characterId(),Instant.parse(ticket.createdAt()),ledger -> {
            int before=ledger.miss(hunt);
            var outcome=ledger.clear(hunt,ticket::roll,ticket.locked());
            receipt[0]=new Receipt(outcome.name(),operator,reason,before,ledger.miss(hunt));
        });
        if (values.receipt(owner,type,key,receipt[0].encode())!=1) throw new IllegalStateException();
        return receipt[0];
    }

    private String read(int id, ExtendType type,String key) {
        String row=values.get(String.valueOf(id),type.getType(),key);
        if (row!=null && row.isBlank()) throw new IllegalStateException();
        return row;
    }

    @Transactional(readOnly = true)
    public ArtisanLedger load(int account, int role, Instant at) {
        var ledger=ArtisanLedger.read(read(account,ExtendType.ACCOUNT_EXTEND,KEY),
                read(role,ExtendType.CHARACTER_EXTEND,KEY),at);
        ledger.restoreCraft(read(account,ExtendType.ACCOUNT_EXTEND,CRAFT),
                read(role,ExtendType.CHARACTER_EXTEND,CRAFT));
        return ledger;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class, timeout = 5)
    public ArtisanLedger change(int account,int role,Instant at,Consumer<ArtisanLedger> action) {
        ArtisanLedger ledger=load(account,role,at);
        String before=ledger.role();
        String oldBag=ledger.craft().account(), oldPersonal=ledger.craft().role();
        action.accept(ledger);
        values.save(String.valueOf(account), ExtendType.ACCOUNT_EXTEND.getType(), KEY,ledger.account());
        if (!before.equals(ledger.role()))
            values.save(String.valueOf(role), ExtendType.CHARACTER_EXTEND.getType(), KEY,ledger.role());
        if (!oldBag.equals(ledger.craft().account()))
            values.save(String.valueOf(account),ExtendType.ACCOUNT_EXTEND.getType(),
                    CRAFT,ledger.craft().account());
        if (!oldPersonal.equals(ledger.craft().role()))
            values.save(String.valueOf(role),ExtendType.CHARACTER_EXTEND.getType(),
                    CRAFT,ledger.craft().role());
        return ledger;
    }
}
