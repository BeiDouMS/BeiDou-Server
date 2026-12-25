package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.NewYearCardRecordDataMapper;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class NewYearCardRecordDataService extends MapperService<NewYearCardRecordDataMapper> {
    @Autowired
    public NewYearCardRecordDataService(NewYearCardRecordDataMapper mapper) {
        super(NewYearCardRecordDataMapper.class, mapper);
    }

    private NewYearCardRecordDataService(Connection connection, boolean owned) {
        super(NewYearCardRecordDataMapper.class, connection, owned);
    }

    public static NewYearCardRecordDataService open() throws SQLException {
        return new NewYearCardRecordDataService(DatabaseConnection.getConnection(), true);
    }

    public int saveNewYearCardInsertNewyear(int value1, String value2, int value3, String value4, String value5, boolean value6, boolean value7, boolean value8, long value9, long value10, GeneratedId generated) throws SQLException {
        return mapped(m -> m.saveNewYearCardInsertNewyear(value1, value2, value3, value4, value5, value6, value7, value8, value9, value10, generated));
    }

    public int updateNewYearCard(long timereceived, int id) throws SQLException {
        return mapped(m -> m.updateNewYearCard(timereceived, id));
    }

    public List<StoreRow> loadNewYearCardSelectNewyear(int id) throws SQLException {
        return mapped(m -> m.loadNewYearCardSelectNewyear(id));
    }

    public int deleteNewYearCard(int id) throws SQLException {
        return mapped(m -> m.deleteNewYearCard(id));
    }
}
