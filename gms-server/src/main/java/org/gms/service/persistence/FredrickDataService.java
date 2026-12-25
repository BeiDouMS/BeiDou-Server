package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.gms.dao.mapper.persistence.FredrickDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class FredrickDataService extends MapperService<FredrickDataMapper> {
    @Autowired
    public FredrickDataService(FredrickDataMapper mapper) {
        super(FredrickDataMapper.class, mapper);
    }

    private FredrickDataService(Connection connection, boolean owned) {
        super(FredrickDataMapper.class, connection, owned);
    }

    public static FredrickDataService open() throws SQLException {
        return new FredrickDataService(DatabaseConnection.getConnection(), true);
    }

    public static FredrickDataService using(Connection connection) {
        return new FredrickDataService(connection, false);
    }

    public List<StoreRow> netMesoSelectFredstorage(int cid, boolean lock) throws SQLException {
        return mapped(m -> m.netMesoSelectFredstorage(cid, lock));
    }

    public List<StoreRow> manifestSelectInventoryitems(int itemType, int cid, boolean lock) throws SQLException {
        return mapped(m -> m.manifestSelectInventoryitems(itemType, cid, lock));
    }

    public int removeFredrickLogDeleteFredstorage(int cid) throws SQLException {
        return mapped(m -> m.removeFredrickLogDeleteFredstorage(cid));
    }

    public int insertFredrickLogInsertFredstorage(int cid, Timestamp timestamp) throws SQLException {
        return mapped(m -> m.insertFredrickLogInsertFredstorage(cid, timestamp));
    }

    public int removeFredrickRemindersDeleteNotes(String fieldFrom, String to) throws SQLException {
        return mapped(m -> m.removeFredrickRemindersDeleteNotes(fieldFrom, to));
    }

    public List<StoreRow> runFredrickScheduleSelectFredstorage() throws SQLException {
        return mapped(m -> m.runFredrickScheduleSelectFredstorage());
    }

    public int runFredrickScheduleDeleteInventoryitems(int type, int characterid) throws SQLException {
        return mapped(m -> m.runFredrickScheduleDeleteInventoryitems(type, characterid));
    }

    public int runFredrickScheduleUpdateCharacters(int id) throws SQLException {
        return mapped(m -> m.runFredrickScheduleUpdateCharacters(id));
    }

    public int runFredrickScheduleUpdateFredstorage(int daynotes, int cid) throws SQLException {
        return mapped(m -> m.runFredrickScheduleUpdateFredstorage(daynotes, cid));
    }

    public List<StoreRow> writeSelectCharacters(int id) throws SQLException {
        return mapped(m -> m.writeSelectCharacters(id));
    }

    public int writeDeleteInventoryitems(int type, int characterid) throws SQLException {
        return mapped(m -> m.writeDeleteInventoryitems(type, characterid));
    }

    public int writeUpdateCharacters(long meso, int id) throws SQLException {
        return mapped(m -> m.writeUpdateCharacters(meso, id));
    }

    public record RemoveFredrickRemindersDeleteNotesRow(String fieldFrom, String to) {}

    public void removeFredrickRemindersDeleteNotesBatch(List<RemoveFredrickRemindersDeleteNotesRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.removeFredrickRemindersDeleteNotes(row.fieldFrom(), row.to()));
    }

    public record RunFredrickScheduleDeleteInventoryitemsRow(int type, int characterid) {}

    public void runFredrickScheduleDeleteInventoryitemsBatch(List<RunFredrickScheduleDeleteInventoryitemsRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.runFredrickScheduleDeleteInventoryitems(row.type(), row.characterid()));
    }

    public record RunFredrickScheduleUpdateCharactersRow(int id) {}

    public void runFredrickScheduleUpdateCharactersBatch(List<RunFredrickScheduleUpdateCharactersRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.runFredrickScheduleUpdateCharacters(row.id()));
    }

    public record RemoveFredrickLogDeleteFredstorageRow(int cid) {}

    public void removeFredrickLogDeleteFredstorageBatch(List<RemoveFredrickLogDeleteFredstorageRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.removeFredrickLogDeleteFredstorage(row.cid()));
    }

    public record RunFredrickScheduleUpdateFredstorageRow(int daynotes, int cid) {}

    public void runFredrickScheduleUpdateFredstorageBatch(List<RunFredrickScheduleUpdateFredstorageRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.runFredrickScheduleUpdateFredstorage(row.daynotes(), row.cid()));
    }
}
