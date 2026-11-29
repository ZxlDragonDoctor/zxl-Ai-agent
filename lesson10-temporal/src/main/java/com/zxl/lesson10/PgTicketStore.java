package com.zxl.lesson10;

import io.temporal.failure.ApplicationFailure;
import java.sql.*;
import java.util.*;

/** Business truth, separate from Temporal history and the lesson-9 scheduler. */
public final class PgTicketStore {
    private final String url,user,password;
    public PgTicketStore(String url,String user,String password) {
        if(url==null || !url.matches("jdbc:postgresql://[^/]+/lesson10_temporal(?:\\?.*)?"))
            throw new IllegalArgumentException("Use the dedicated lesson10_temporal database");
        this.url=url; this.user=user; this.password=password;
    }
    private Connection open() throws SQLException {
        Properties properties=new Properties(); properties.setProperty("user",Objects.requireNonNull(user));
        properties.setProperty("password",Objects.requireNonNull(password));
        properties.setProperty("connectTimeout","5"); properties.setProperty("socketTimeout","10");
        return DriverManager.getConnection(url,properties);
    }
    public void migrate() throws Exception {
        try(Connection c=open(); var input=PgTicketStore.class.getResourceAsStream("/db/V1__lesson10.sql")) {
            if(input==null) throw new IllegalStateException("Migration missing");
            c.setAutoCommit(false);
            try(var statement=c.createStatement()) {
                statement.setQueryTimeout(5);
                statement.execute("SELECT pg_advisory_xact_lock(101031)");
                statement.execute(new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
                c.commit();
            }
        }
    }
    public Receipt create(Draft draft,long deadlineAt) {
        try(Connection c=open()) {
            c.setAutoCommit(false);
            try {
                try(var timeout=c.createStatement()) { timeout.execute("SET LOCAL lock_timeout='5s'"); timeout.execute("SET LOCAL statement_timeout='5s'"); }
                try(var insert=c.prepareStatement("INSERT INTO lesson10_demo.operation(scope,operation_id,fingerprint) VALUES('lesson10-demo',?,?) ON CONFLICT DO NOTHING")) {
                    insert.setString(1,draft.operationId()); insert.setString(2,draft.fingerprint()); insert.executeUpdate();
                }
                String existing;
                try(var lock=c.prepareStatement("SELECT fingerprint,ticket_id FROM lesson10_demo.operation WHERE scope='lesson10-demo' AND operation_id=? FOR UPDATE")) {
                    lock.setString(1,draft.operationId());
                    try(var row=lock.executeQuery()) {
                        if(!row.next()) throw new SQLException("Missing operation after insert");
                        if(!draft.fingerprint().equals(row.getString(1))) throw ApplicationFailure.newNonRetryableFailure("Operation payload conflict","OPERATION_CONFLICT");
                        existing=row.getString(2);
                    }
                }
                // A previous committed result remains discoverable even after the business deadline.
                if(existing!=null) { c.commit(); return new Receipt(draft.operationId(),existing,true); }
                try(var time=c.createStatement(); var row=time.executeQuery("SELECT (EXTRACT(EPOCH FROM clock_timestamp())*1000)::bigint")) {
                    row.next(); if(row.getLong(1)>=deadlineAt) throw ApplicationFailure.newNonRetryableFailure("Absolute business deadline exceeded","DEADLINE_EXCEEDED");
                }
                String id=UUID.randomUUID().toString();
                try(var ticket=c.prepareStatement("INSERT INTO lesson10_demo.ticket(ticket_id,operation_id,title,description) VALUES(?,?,?,?)")) {
                    ticket.setString(1,id); ticket.setString(2,draft.operationId()); ticket.setString(3,draft.title()); ticket.setString(4,draft.description()); ticket.executeUpdate();
                }
                try(var operation=c.prepareStatement("UPDATE lesson10_demo.operation SET ticket_id=? WHERE scope='lesson10-demo' AND operation_id=?")) {
                    operation.setString(1,id); operation.setString(2,draft.operationId()); operation.executeUpdate();
                }
                c.commit(); return new Receipt(draft.operationId(),id,false);
            } catch(SQLException | RuntimeException failure) { c.rollback(); throw failure; }
        } catch(SQLException failure) { throw ApplicationFailure.newFailure("Business database temporarily unavailable","DATABASE_TRANSIENT"); }
    }
    public long ticketCount(String operationId) {
        try(Connection c=open(); var statement=c.prepareStatement("SELECT COUNT(*) FROM lesson10_demo.ticket WHERE operation_id=?")) {
            statement.setString(1,operationId); try(var rows=statement.executeQuery()) { rows.next(); return rows.getLong(1); }
        } catch(SQLException failure) { throw new IllegalStateException("Unable to verify business state",failure); }
    }
}
