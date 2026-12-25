package org.gms.server.artisan;

import org.gms.constants.string.ExtendType;
import org.gms.util.ExtendUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.function.Consumer;

/** 复用现有按账号和角色区分的扩展值，不依赖凌晨清理任务。外层账号锁在事务提交后才释放。 */
@Service
public class ArtisanStore {
    private static final String KEY = "xy083.artisan.v1";

    private static String read(int id, ExtendType type) {
        var row = ExtendUtil.getExtendValue(String.valueOf(id),type.getType(),KEY);
        if (row==null) return null;
        if (row.getExtendValue()==null) throw new IllegalStateException();
        return row.getExtendValue();
    }

    @Transactional(readOnly = true)
    public ArtisanLedger load(int account, int role, Instant at) {
        return ArtisanLedger.read(read(account,ExtendType.ACCOUNT_EXTEND),read(role,ExtendType.CHARACTER_EXTEND),at);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class, timeout = 5)
    public ArtisanLedger change(int account,int role,Instant at,Consumer<ArtisanLedger> action) {
        ArtisanLedger ledger=load(account,role,at);
        String before=ledger.role();
        action.accept(ledger);
        ExtendUtil.saveOrUpdateExtendValue(String.valueOf(account), ExtendType.ACCOUNT_EXTEND.getType(), KEY,ledger.account());
        if (!before.equals(ledger.role()))
            ExtendUtil.saveOrUpdateExtendValue(String.valueOf(role), ExtendType.CHARACTER_EXTEND.getType(), KEY,ledger.role());
        return ledger;
    }
}
