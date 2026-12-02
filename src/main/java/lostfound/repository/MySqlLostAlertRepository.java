package lostfound.repository;

import lostfound.domain.LostAlert;
import lostfound.exception.LostFoundException;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 분실 알림 신청 MySQL 저장소 (JDBC). 습득물과 같은 DB의 lost_alerts 테이블을 쓰므로,
 * 여러 창구 PC가 같은 DB에 연결하면 어느 PC에서 등록한 습득물이든 같은 신청 목록과 비교된다.
 */
public class MySqlLostAlertRepository implements LostAlertRepository {

    static final String CREATE_TABLE = """
            CREATE TABLE IF NOT EXISTS lost_alerts (
                id              VARCHAR(20)  NOT NULL PRIMARY KEY,
                created_at      DATE         NOT NULL,
                category        VARCHAR(20)  NOT NULL,
                color           VARCHAR(20)  NOT NULL,
                lost_date       VARCHAR(10)  NOT NULL DEFAULT '',
                building        VARCHAR(30)  NOT NULL,
                floor_no        VARCHAR(4)   NOT NULL DEFAULT '',
                detail_text     VARCHAR(500) NOT NULL DEFAULT '',
                contact         VARCHAR(100) NOT NULL,
                status          VARCHAR(20)  NOT NULL,
                matched_item_id VARCHAR(20)  NOT NULL DEFAULT '',
                matched_score   INT          NOT NULL DEFAULT 0
            ) DEFAULT CHARSET = utf8mb4""";

    static final String COLUMNS = "id, created_at, category, color, lost_date, building, floor_no, "
            + "detail_text, contact, status, matched_item_id, matched_score";

    static final String UPSERT = "INSERT INTO lost_alerts (" + COLUMNS + ") "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
            + "ON DUPLICATE KEY UPDATE status = VALUES(status), matched_item_id = VALUES(matched_item_id), "
            + "matched_score = VALUES(matched_score)";

    private final String url;
    private final String user;
    private final String password;

    public MySqlLostAlertRepository(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
        try (Connection conn = connect(); Statement st = conn.createStatement()) {
            st.execute(CREATE_TABLE);
        } catch (SQLException e) {
            throw new LostFoundException("MySQL에 연결하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    @Override
    public void save(LostAlert alert) {
        String[] f = LostAlertCodec.fields(alert);
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(UPSERT)) {
            for (int i = 0; i < f.length; i++) {
                switch (i) {
                    case 1 -> ps.setDate(i + 1, java.sql.Date.valueOf(alert.getCreatedAt()));
                    case 11 -> ps.setInt(i + 1, alert.getMatchedScore());
                    default -> ps.setString(i + 1, f[i]);
                }
            }
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new LostFoundException("알림 신청을 DB에 저장하지 못했습니다: " + e.getMessage(), e);
        }
    }

    @Override
    public List<LostAlert> findAll() {
        List<LostAlert> list = new ArrayList<>();
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM lost_alerts ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    list.add(toAlert(rs));
                } catch (RuntimeException e) {
                    System.err.println("[알림 DB] 읽을 수 없는 행 건너뜀: " + e.getMessage());
                }
            }
        } catch (SQLException e) {
            throw new LostFoundException("알림 신청 목록을 읽지 못했습니다: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public Optional<LostAlert> findById(String id) {
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM lost_alerts WHERE id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(toAlert(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new LostFoundException("알림 신청을 찾지 못했습니다: " + e.getMessage(), e);
        }
    }

    @Override
    public void delete(String id) {
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement("DELETE FROM lost_alerts WHERE id = ?")) {
            ps.setString(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new LostFoundException("알림 신청을 지우지 못했습니다: " + e.getMessage(), e);
        }
    }

    private static LostAlert toAlert(ResultSet rs) throws SQLException {
        return LostAlertCodec.fromFields(new String[]{
                rs.getString("id"), rs.getDate("created_at").toLocalDate().toString(), rs.getString("category"),
                rs.getString("color"), rs.getString("lost_date"), rs.getString("building"), rs.getString("floor_no"),
                rs.getString("detail_text"), rs.getString("contact"), rs.getString("status"),
                rs.getString("matched_item_id"), String.valueOf(rs.getInt("matched_score"))
        });
    }
}
