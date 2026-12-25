package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.PlayerLoggedinDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PlayerLoggedinDataService extends MapperService<PlayerLoggedinDataMapper> {
    @Autowired
    public PlayerLoggedinDataService(PlayerLoggedinDataMapper mapper) {
        super(PlayerLoggedinDataMapper.class, mapper);
    }

    private PlayerLoggedinDataService(Connection connection, boolean owned) {
        super(PlayerLoggedinDataMapper.class, connection, owned);
    }

    public static PlayerLoggedinDataService open() throws SQLException {
        return new PlayerLoggedinDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> showDueyNotificationSelectDueypackages(int receiverId) throws SQLException {
        return mapped(m -> m.showDueyNotificationSelectDueypackages(receiverId));
    }

    public int showDueyNotificationUpdateDueypackages(int receiverId) throws SQLException {
        return mapped(m -> m.showDueyNotificationUpdateDueypackages(receiverId));
    }
}
