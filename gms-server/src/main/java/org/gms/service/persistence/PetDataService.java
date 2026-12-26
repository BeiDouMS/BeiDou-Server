package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.PetDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PetDataService extends MapperService<PetDataMapper> {
    @Autowired
    public PetDataService(PetDataMapper mapper) {
        super(PetDataMapper.class, mapper);
    }

    private PetDataService(Connection connection, boolean owned) {
        super(PetDataMapper.class, connection, owned);
    }

    public static PetDataService open() throws SQLException {
        return new PetDataService(DatabaseConnection.getConnection(), true);
    }

    public static PetDataService using(Connection connection) {
        return new PetDataService(connection, false);
    }

    public StoreRow lockPet(int petid) throws SQLException {
        return mapped(m -> m.lockPet(petid));
    }

    public List<StoreRow> loadFromDbSelectPets(int petid) throws SQLException {
        return mapped(m -> m.loadFromDbSelectPets(petid));
    }

    public int saveToDbUpdatePets(String name, int level, int closeness, int fullness, int summoned, int flag, int petid) throws SQLException {
        return mapped(m -> m.saveToDbUpdatePets(name, level, closeness, fullness, summoned, flag, petid));
    }

    public int createPetInsertPets(int petid, String name) throws SQLException {
        return mapped(m -> m.createPetInsertPets(petid, name));
    }

    public int createPetInsertPets2(int petid, String name, byte level, int closeness, int fullness) throws SQLException {
        return mapped(m -> m.createPetInsertPets2(petid, name, level, closeness, fullness));
    }
}
