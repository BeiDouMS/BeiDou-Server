package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.MonsterBookDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class MonsterBookDataService extends MapperService<MonsterBookDataMapper> {
    @Autowired
    public MonsterBookDataService(MonsterBookDataMapper mapper) {
        super(MonsterBookDataMapper.class, mapper);
    }

    private MonsterBookDataService(Connection connection, boolean owned) {
        super(MonsterBookDataMapper.class, connection, owned);
    }

    public static MonsterBookDataService open() throws SQLException {
        return new MonsterBookDataService(DatabaseConnection.getConnection(), true);
    }

    public static MonsterBookDataService using(Connection connection) {
        return new MonsterBookDataService(connection, false);
    }

    public int saveCardsInsertMonsterbook(int charid, int cardid, int level, int level4) throws SQLException {
        return mapped(m -> m.saveCardsInsertMonsterbook(charid, cardid, level, level4));
    }

    public List<StoreRow> getCardTierSizeSelectMonstercarddata() throws SQLException {
        return mapped(m -> m.getCardTierSizeSelectMonstercarddata());
    }

    public record SaveCardsInsertMonsterbookRow(int charid, int cardid, int level, int level4) {}

    public void saveCardsInsertMonsterbookBatch(List<SaveCardsInsertMonsterbookRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.saveCardsInsertMonsterbook(row.charid(), row.cardid(), row.level(), row.level4()));
    }
}
