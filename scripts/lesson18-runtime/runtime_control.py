"""Trusted host control state, not worker data or authorization."""
import os
from pathlib import Path
import re
import sqlite3
import time
import uuid

PREFIX = 'zxl-lesson18-excerpt-'
ACTIVE = ('ACTIVE', 'CLEANUP_REQUIRED')


class RuntimeFailure(RuntimeError):
    def __init__(self, code):
        self.code = code
        super().__init__(code)


class Deadline:
    def __init__(self, seconds, cancelled=lambda: False):
        self.end = time.monotonic() + seconds
        self.cancelled = cancelled
        self._maintenance = None

    def remaining(self):
        if self.cancelled():
            raise RuntimeFailure('CANCELLED')
        value = self.end - time.monotonic()
        if value <= 0:
            raise RuntimeFailure('TIMED_OUT')
        return value

    def maintenance(self):
        if self._maintenance is None:
            self._maintenance = Deadline(5)
        return self._maintenance


class RuntimeControl:
    """Capacity is shared by processes using this same trusted deployment database."""
    def __init__(self, path=None):
        configured = path or os.environ.get('LESSON18_RUNTIME_DB')
        self.path = Path(configured) if configured else Path(__file__).resolve().parents[2] / 'target/lesson18-runtime/control.sqlite3'
        if not self.path.is_absolute():
            raise RuntimeFailure('STATE_UNAVAILABLE')
        try:
            self.path.parent.mkdir(parents=True, exist_ok=True)
        except OSError:
            raise RuntimeFailure('STATE_UNAVAILABLE') from None

    def _tx(self, action, deadline=None):
        deadline = deadline or Deadline(5)
        while True:
            deadline.remaining()
            connection = None
            try:
                connection = sqlite3.connect(str(self.path), timeout=min(.05, deadline.remaining()), isolation_level=None)
                connection.row_factory = sqlite3.Row
                connection.execute('BEGIN IMMEDIATE')
                connection.execute('CREATE TABLE IF NOT EXISTS runtime_run (seq INTEGER PRIMARY KEY AUTOINCREMENT, run_id TEXT UNIQUE NOT NULL, name TEXT NOT NULL, state TEXT NOT NULL, outcome TEXT, cleanup TEXT NOT NULL, expires REAL NOT NULL)')
                value = action(connection)
                connection.commit()
                return value
            except sqlite3.OperationalError as error:
                if 'locked' not in str(error).lower():
                    raise RuntimeFailure('STATE_UNAVAILABLE') from None
            except sqlite3.DatabaseError:
                raise RuntimeFailure('STATE_UNAVAILABLE') from None
            finally:
                if connection is not None:
                    connection.close()
            time.sleep(min(.01, deadline.remaining()))

    def admit(self, deadline):
        run = uuid.uuid4().hex
        name = PREFIX + run
        def register(c):
            # Expiry can release only WAITING entries: they have never started a container.
            c.execute("UPDATE runtime_run SET state='TIMED_OUT',outcome='TIMED_OUT' WHERE state='WAITING' AND expires<=?", (time.time(),))
            waiting = c.execute("SELECT count(*) FROM runtime_run WHERE state='WAITING'").fetchone()[0]
            if waiting >= 4:
                raise RuntimeFailure('CAPACITY')
            c.execute("INSERT INTO runtime_run(run_id,name,state,cleanup,expires) VALUES (?,?,'WAITING','NONE',?)", (run, name, time.time()+deadline.remaining()))
            c.execute("DELETE FROM runtime_run WHERE state NOT IN ('WAITING','ACTIVE','CLEANUP_REQUIRED') AND seq IN (SELECT seq FROM runtime_run WHERE state NOT IN ('WAITING','ACTIVE','CLEANUP_REQUIRED') ORDER BY seq DESC LIMIT -1 OFFSET 1000)")
        self._tx(register, deadline)
        try:
            while True:
                deadline.remaining()
                def claim(c):
                    row = c.execute('SELECT state,outcome,seq FROM runtime_run WHERE run_id=?', (run,)).fetchone()
                    if row['state'] != 'WAITING':
                        raise RuntimeFailure(row['outcome'] or 'STATE_UNAVAILABLE')
                    active = c.execute("SELECT count(*) FROM runtime_run WHERE state IN ('ACTIVE','CLEANUP_REQUIRED')").fetchone()[0]
                    first = c.execute("SELECT min(seq) FROM runtime_run WHERE state='WAITING'").fetchone()[0]
                    if active < 2 and row['seq'] == first:
                        deadline.remaining()
                        c.execute("UPDATE runtime_run SET state='ACTIVE',cleanup='PENDING' WHERE run_id=?", (run,))
                        return True
                    return False
                if self._tx(claim, deadline):
                    return run, name
                time.sleep(min(.02, deadline.remaining()))
        except RuntimeFailure as failure:
            self._tx(lambda c: c.execute("UPDATE runtime_run SET state=?,outcome=? WHERE run_id=? AND state='WAITING'", (failure.code, failure.code, run)))
            raise

    def finish(self, run, outcome, cleaned, deadline=None):
        def update(c):
            row = c.execute('SELECT state FROM runtime_run WHERE run_id=?', (run,)).fetchone()
            if row is None or row['state'] != 'ACTIVE':
                raise RuntimeFailure('STATE_UNAVAILABLE')
            final = outcome
            if final == 'SUCCEEDED' and cleaned:
                try:
                    deadline.remaining()
                except RuntimeFailure as failure:
                    final = failure.code
            if not cleaned:
                state, cleanup = 'CLEANUP_REQUIRED', 'REQUIRED'
                if final == 'SUCCEEDED':
                    final = 'CLEANUP_REQUIRED'
            else:
                state = final if final in ('SUCCEEDED', 'CANCELLED', 'TIMED_OUT') else 'FAILED'
                cleanup = 'VERIFIED'
            c.execute('UPDATE runtime_run SET state=?,outcome=?,cleanup=? WHERE run_id=?', (state, final, cleanup, run))
            return final
        return self._tx(update)

    def row(self, run):
        if not isinstance(run, str) or not re.fullmatch('[0-9a-f]{32}', run):
            raise RuntimeFailure('INVALID_RUN')
        def read(c):
            row = c.execute('SELECT * FROM runtime_run WHERE run_id=?', (run,)).fetchone()
            if row is None:
                raise RuntimeFailure('INVALID_RUN')
            return dict(row)
        return self._tx(read)

    def records(self):
        return self._tx(lambda c: [dict(r) for r in c.execute('SELECT * FROM runtime_run ORDER BY seq')])

    def retry_cleanup(self, run, cleanup):
        if not isinstance(run, str) or not re.fullmatch('[0-9a-f]{32}', run):
            raise RuntimeFailure('INVALID_RUN')
        row = self.row(run)
        if row['state'] != 'CLEANUP_REQUIRED' or row['name'] != PREFIX + run:
            raise RuntimeFailure('INVALID_RUN')
        if not cleanup(row['name']):
            raise RuntimeFailure('CLEANUP_REQUIRED')
        def close(c):
            c.execute("UPDATE runtime_run SET state=CASE WHEN outcome IN ('CANCELLED','TIMED_OUT') THEN outcome ELSE 'FAILED' END,cleanup='VERIFIED' WHERE run_id=? AND state='CLEANUP_REQUIRED'", (run,))
        self._tx(close)

    def recover_interrupted(self, run, cleanup):
        """Explicit trusted operator action, not an automatic lease-expiry refund.

        This may interrupt a still-live owner. Its later finish must fail, so a
        recovered run cannot publish success or reuse the old container identity.
        """
        row = self.row(run)
        if row['name'] != PREFIX + run or row['state'] != 'ACTIVE':
            raise RuntimeFailure('INVALID_RUN')
        def mark(c):
            changed = c.execute("UPDATE runtime_run SET state='CLEANUP_REQUIRED',outcome='INTERRUPTED',cleanup='REQUIRED' WHERE run_id=? AND state='ACTIVE'", (run,)).rowcount
            if changed != 1:
                raise RuntimeFailure('INVALID_RUN')
        self._tx(mark)
        self.retry_cleanup(run, cleanup)
