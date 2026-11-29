package com.zxl.lesson10;

import java.sql.DriverManager;

/** Delete only the exact random operation created by this test, never truncate shared tables. */
final class PgTestSupport {
    static void clean(String operation) throws Exception {
        try(var c=DriverManager.getConnection(System.getenv("LESSON10_PG_URL"),System.getenv("LESSON10_PG_USER"),System.getenv("LESSON10_PG_PASSWORD"))) {
            c.setAutoCommit(false);
            for(String table:new String[]{"ticket","operation"}) {
                try(var delete=c.prepareStatement("DELETE FROM lesson10_demo."+table+" WHERE operation_id=?")) {
                    delete.setString(1,operation); delete.executeUpdate();
                }
            }
            c.commit();
        }
    }
}
