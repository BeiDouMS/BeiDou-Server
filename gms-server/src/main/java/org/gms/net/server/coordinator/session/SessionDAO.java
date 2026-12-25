package org.gms.net.server.coordinator.session;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.SessionDataService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class SessionDAO {
    private static final Logger log = LoggerFactory.getLogger(SessionDAO.class);

    public static void deleteExpiredHwidAccounts() {
        try (var store = SessionDataService.open()) {
            store.deleteExpiredHwidAccountsDeleteHwidaccounts();
        } catch (SQLException e) {
            log.warn("Failed to delete expired hwidaccounts", e);
        }
    }

    public static List<Hwid> getHwidsForAccount(Connection con, int accountId) throws SQLException {
        final List<Hwid> hwids = new ArrayList<>();

        {
            {
                for (StoreRow rs : SessionDataService.using(con).getHwidsForAccountSelectHwidaccounts(accountId)) {
                    hwids.add(new Hwid(rs.getString("hwid")));
                }
            }
        }

        return hwids;
    }

    public static void registerAccountAccess(Connection con, int accountId, Hwid hwid, Instant expiry)
            throws SQLException {
        if (hwid == null) {
            throw new IllegalArgumentException("Hwid must not be null");
        }

        SessionDataService.using(con).registerAccountAccessInsertHwidaccounts(accountId, hwid.hwid(), Timestamp.from(expiry));
    }

    public static List<HwidRelevance> getHwidRelevance(Connection con, int accountId) throws SQLException {
        final List<HwidRelevance> hwidRelevances = new ArrayList<>();

        {
            {
                for (StoreRow rs : SessionDataService.using(con).getHwidRelevanceSelectHwidaccounts(accountId)) {
                    String hwid = rs.getString("hwid");
                    int relevance = rs.getInt("relevance");
                    hwidRelevances.add(new HwidRelevance(hwid, relevance));
                }
            }
        }

        return hwidRelevances;
    }

    public static void updateAccountAccess(Connection con, Hwid hwid, int accountId, Instant expiry, int loginRelevance)
            throws SQLException {
        SessionDataService.using(con).updateAccountAccessUpdateHwidaccounts(loginRelevance, Timestamp.from(expiry), accountId, hwid.hwid());
    }
}
