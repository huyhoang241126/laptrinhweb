package com.example.cafe.report;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * B13.2c — I7: Cô lập cơ sở dữ liệu theo service & nguyên tắc đặc quyền tối thiểu của report_app:
 * - report_migrator sở hữu schema và chạy DDL.
 * - report_app chỉ được SELECT, INSERT trên audit_log; mọi UPDATE/DELETE phải bị MySQL từ chối.
 */
class DatabaseIsolationIT {

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.4"))
            .withDatabaseName("report_db")
            .withUsername("root")
            .withPassword("root_pass");

    @Test
    void i7_reportAppCanInsertAuditLogButCannotUpdateOrDelete() throws Exception {
        if (!MYSQL.isRunning()) {
            MYSQL.start();
        }

        // 1. Thiết lập bảng audit_log và tài khoản report_app đúng như deploy/mysql/init.sql
        try (Connection rootConn = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
             Statement st = rootConn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS report_db.audit_log (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY,
                        actor_id BIGINT,
                        action VARCHAR(64) NOT NULL,
                        entity_type VARCHAR(64),
                        entity_id VARCHAR(64),
                        at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            st.execute("CREATE USER IF NOT EXISTS 'report_app'@'%' IDENTIFIED BY 'report_app_pass'");
            st.execute("REVOKE ALL PRIVILEGES, GRANT OPTION FROM 'report_app'@'%'");
            st.execute("GRANT SELECT, INSERT ON report_db.audit_log TO 'report_app'@'%'");
            st.execute("FLUSH PRIVILEGES");
        }

        // 2. Kết nối bằng report_app: INSERT & SELECT thành công, UPDATE & DELETE bị từ chối
        try (Connection appConn = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), "report_app", "report_app_pass");
             Statement st = appConn.createStatement()) {

            int inserted = st.executeUpdate(
                    "INSERT INTO report_db.audit_log(actor_id, action, entity_type, entity_id) VALUES (1, 'ORDER_CANCELLED', 'ORDER', '10')");
            assertThat(inserted).isEqualTo(1);

            assertThatThrownBy(() -> st.executeUpdate(
                    "UPDATE report_db.audit_log SET action = 'TAMPERED' WHERE entity_id = '10'"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("UPDATE command denied");

            assertThatThrownBy(() -> st.executeUpdate(
                    "DELETE FROM report_db.audit_log WHERE entity_id = '10'"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("DELETE command denied");
        }
    }
}

