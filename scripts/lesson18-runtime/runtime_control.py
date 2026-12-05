"""Trusted host control state, not worker data or authorization."""
import os
import hashlib
from contextlib import contextmanager
from pathlib import Path
import re
import sqlite3
import stat
import time
import uuid

PREFIX = 'zxl-lesson18-excerpt-'
ACTIVE = ('ACTIVE', 'CLEANUP_REQUIRED')
LOCK_STRIPES = 16
DEFAULT_DB_MAX_BYTES = 4 * 1024 * 1024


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
        self.path = self.path.resolve()
        try:
            self.db_max_bytes = int(os.environ.get('LESSON18_RUNTIME_DB_MAX_BYTES', str(DEFAULT_DB_MAX_BYTES)))
        except ValueError:
            raise RuntimeFailure('INVALID_STATE_QUOTA') from None
        if not 65536 <= self.db_max_bytes <= 64 * 1024 * 1024 or self.db_max_bytes % 4096:
            raise RuntimeFailure('INVALID_STATE_QUOTA')
        # DB <= max; DELETE journal <= 2*max + sector/header allowance.
        # Fixed lock slots also consume filesystem allocation, not just one byte.
        # This is a managed-file envelope, not an OS/filesystem quota or inode quota.
        self.journal_max_bytes = 2 * self.db_max_bytes + 65536
        self.managed_max_bytes = 3 * self.db_max_bytes + 131072
        try:
            self.path.parent.mkdir(parents=True, exist_ok=True)
        except OSError:
            raise RuntimeFailure('STATE_UNAVAILABLE') from None

    def _check_files(self):
        """No WAL, unknown sidecars, legacy lock migration or external file writers."""
        try:
            total = 0
            for file in self.path.parent.glob(self.path.name + '*'):
                if file == Path(str(self.path) + '.locks'):
                    if file.is_symlink() or not file.is_dir():
                        raise RuntimeFailure('STATE_UNAVAILABLE')
                    for lock in file.iterdir():
                        if re.fullmatch('[0-9a-f]{32}\\.lock', lock.name):
                            # Offline migration only: stop all old owners before retiring these.
                            raise RuntimeFailure('STATE_MIGRATION_REQUIRED')
                        if (not re.fullmatch('stripe-(0[0-9]|1[0-5])\\.lock', lock.name)
                                or lock.is_symlink() or not lock.is_file() or lock.stat().st_size > 1):
                            raise RuntimeFailure('STATE_UNAVAILABLE')
                        total += 4096
                elif file == self.path or file == Path(str(self.path) + '-journal'):
                    limit = self.db_max_bytes if file == self.path else self.journal_max_bytes
                    try:
                        metadata = file.lstat()
                    except FileNotFoundError:
                        # Another writer may have just committed its DELETE journal.
                        continue
                    if not stat.S_ISREG(metadata.st_mode):
                        raise RuntimeFailure('STATE_UNAVAILABLE')
                    size = metadata.st_size
                    if size > limit:
                        raise RuntimeFailure('STATE_QUOTA')
                    total += size
                else:
                    raise RuntimeFailure('STATE_UNAVAILABLE')
            if total > self.managed_max_bytes:
                raise RuntimeFailure('STATE_QUOTA')
        except FileNotFoundError:
            raise RuntimeFailure('STATE_UNAVAILABLE') from None
        except OSError:
            raise RuntimeFailure('STATE_UNAVAILABLE') from None

    def _tx(self, action, deadline=None):
        deadline = deadline or Deadline(5)
        while True:
            deadline.remaining()
            connection = None
            try:
                self._check_files()
                connection = sqlite3.connect(str(self.path), timeout=min(.05, deadline.remaining()), isolation_level=None)
                connection.row_factory = sqlite3.Row
                # Every connection enforces the same persisted deployment policy.
                if connection.execute('PRAGMA journal_mode').fetchone()[0].lower() != 'delete':
                    raise RuntimeFailure('STATE_UNAVAILABLE')
                connection.execute('PRAGMA cache_spill=OFF')
                connection.execute('PRAGMA temp_store=MEMORY')
                if (connection.execute('PRAGMA cache_spill').fetchone()[0] != 0
                        or connection.execute('PRAGMA temp_store').fetchone()[0] != 2):
                    raise RuntimeFailure('STATE_UNAVAILABLE')
                page_size = connection.execute('PRAGMA page_size').fetchone()[0]
                pages = self.db_max_bytes // page_size
                if connection.execute('PRAGMA max_page_count=%d' % pages).fetchone()[0] != pages:
                    raise RuntimeFailure('STATE_QUOTA')
                connection.execute('BEGIN IMMEDIATE')
                connection.execute('CREATE TABLE IF NOT EXISTS runtime_policy (singleton INTEGER PRIMARY KEY CHECK(singleton=1), db_max_bytes INTEGER NOT NULL)')
                connection.execute('INSERT OR IGNORE INTO runtime_policy VALUES (1,?)', (self.db_max_bytes,))
                if connection.execute('SELECT db_max_bytes FROM runtime_policy WHERE singleton=1').fetchone()[0] != self.db_max_bytes:
                    raise RuntimeFailure('STATE_QUOTA_MISMATCH')
                connection.execute('CREATE TABLE IF NOT EXISTS runtime_run (seq INTEGER PRIMARY KEY AUTOINCREMENT, run_id TEXT UNIQUE NOT NULL, name TEXT NOT NULL, state TEXT NOT NULL, outcome TEXT, cleanup TEXT NOT NULL, expires REAL NOT NULL)')
                value = action(connection)
                connection.commit()
                self._check_files()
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

    @contextmanager
    def _operation_lock(self, run, deadline):
        if not isinstance(run,str) or not re.fullmatch('[0-9a-f]{32}',run):
            raise RuntimeFailure('INVALID_RUN')
        folder=self.path.parent/(self.path.name+'.locks')
        self._check_files()
        folder.mkdir(parents=True,exist_ok=True)
        # Stable, bounded lock identity. Never unlink: old waiters keep the same inode.
        stripe = int.from_bytes(hashlib.sha256(run.encode('ascii')).digest()[:8], 'big') % LOCK_STRIPES
        descriptor=os.open(str(folder/('stripe-%02d.lock' % stripe)),os.O_CREAT|os.O_RDWR,0o600)
        handle=os.fdopen(descriptor,'r+b',buffering=0)
        if os.fstat(handle.fileno()).st_size==0:
            handle.write(b'0')
        locked=False
        try:
            while not locked:
                deadline.remaining(); handle.seek(0)
                try:
                    if os.name=='nt':
                        import msvcrt
                        msvcrt.locking(handle.fileno(),msvcrt.LK_NBLCK,1)
                    elif os.name=='posix':
                        import fcntl
                        fcntl.flock(handle.fileno(),fcntl.LOCK_EX|fcntl.LOCK_NB)
                    else:
                        raise RuntimeFailure('STATE_UNAVAILABLE')
                    locked=True
                except OSError:
                    time.sleep(min(.01,deadline.remaining()))
            yield
        finally:
            if locked:
                handle.seek(0)
                if os.name=='nt':
                    import msvcrt
                    msvcrt.locking(handle.fileno(),msvcrt.LK_UNLCK,1)
                else:
                    import fcntl
                    fcntl.flock(handle.fileno(),fcntl.LOCK_UN)
            handle.close()

    def dispatch_create(self, run, action, deadline):
        # The OS lock spans durable intent, actual create and acknowledgement.
        # Recovery takes the same lock before declaring the run stopped.
        with self._operation_lock(run,deadline):
            row=self.row(run)
            if row['state']!='ACTIVE' or row['cleanup']!='PENDING':
                raise RuntimeFailure('OWNER_INTERRUPTED')
            self._tx(lambda c:c.execute("UPDATE runtime_run SET cleanup='DISPATCHING' WHERE run_id=?",(run,)),deadline)
            try:
                result=action()
            except BaseException:
                self._tx(lambda c:c.execute("UPDATE runtime_run SET cleanup='UNCERTAIN' WHERE run_id=?",(run,)))
                raise
            acknowledged=getattr(result,'returncode',None)==0
            self._tx(lambda c:c.execute('UPDATE runtime_run SET cleanup=? WHERE run_id=?',('PENDING' if acknowledged else 'UNCERTAIN',run)))
            return result

    def dispatch_start(self, run, action, deadline):
        with self._operation_lock(run,deadline):
            if self.row(run)['state']!='ACTIVE':
                raise RuntimeFailure('OWNER_INTERRUPTED')
            deadline.remaining()
            return action()

    def admit(self, deadline, on_registered=None):
        run = uuid.uuid4().hex
        name = PREFIX + run
        def register(c):
            # Expiry can release only WAITING entries: they have never started a container.
            c.execute("UPDATE runtime_run SET state='TIMED_OUT',outcome='TIMED_OUT' WHERE state='WAITING' AND expires<=?", (time.time(),))
            waiting = c.execute("SELECT count(*) FROM runtime_run WHERE state='WAITING'").fetchone()[0]
            if waiting >= 4:
                raise RuntimeFailure('CAPACITY')
            c.execute("INSERT INTO runtime_run(run_id,name,state,cleanup,expires) VALUES (?,?,'WAITING','NONE',?)", (run, name, time.time()+deadline.remaining()))
            c.execute("DELETE FROM runtime_run WHERE seq IN (SELECT seq FROM runtime_run WHERE state IN ('SUCCEEDED','FAILED','CANCELLED','TIMED_OUT') AND cleanup IN ('VERIFIED','NONE') ORDER BY seq DESC LIMIT -1 OFFSET 1000)")
        self._tx(register, deadline)
        try:
            if on_registered is not None:
                on_registered(run, name)
            while True:
                deadline.remaining()
                def claim(c):
                    c.execute("UPDATE runtime_run SET state='TIMED_OUT',outcome='TIMED_OUT' WHERE state='WAITING' AND expires<=?", (time.time(),))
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
        except BaseException as failure:
            code = failure.code if isinstance(failure, RuntimeFailure) else 'FAILED'
            self._tx(lambda c: c.execute("UPDATE runtime_run SET state=?,outcome=? WHERE run_id=? AND state='WAITING'", (code, code, run)))
            raise

    def finish(self, run, outcome, cleaned, deadline=None):
        def update(c):
            row = c.execute('SELECT state,cleanup FROM runtime_run WHERE run_id=?', (run,)).fetchone()
            if row is None or row['state'] != 'ACTIVE':
                raise RuntimeFailure('STATE_UNAVAILABLE')
            final = outcome
            uncertain=row['cleanup'] in ('DISPATCHING','UNCERTAIN')
            verified=cleaned and not uncertain
            if final == 'SUCCEEDED' and verified:
                try:
                    deadline.remaining()
                except RuntimeFailure as failure:
                    final = failure.code
            if not verified:
                state, cleanup = 'CLEANUP_REQUIRED', 'UNCERTAIN' if uncertain else 'REQUIRED'
                if final == 'SUCCEEDED':
                    final = 'CLEANUP_REQUIRED'
            else:
                state = final if final in ('SUCCEEDED', 'CANCELLED', 'TIMED_OUT') else 'FAILED'
                cleanup = 'VERIFIED'
            c.execute('UPDATE runtime_run SET state=?,outcome=?,cleanup=? WHERE run_id=?', (state, final, cleanup, run))
            return 'CREATE_UNCONFIRMED' if uncertain else final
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
        with self._operation_lock(run,Deadline(5)):
            self._retry_cleanup(run,cleanup)

    def _retry_cleanup(self, run, cleanup):
        if not isinstance(run, str) or not re.fullmatch('[0-9a-f]{32}', run):
            raise RuntimeFailure('INVALID_RUN')
        row = self.row(run)
        if row['state'] != 'CLEANUP_REQUIRED' or row['name'] != PREFIX + run:
            raise RuntimeFailure('INVALID_RUN')
        if row['cleanup'] in ('DISPATCHING','UNCERTAIN'):
            raise RuntimeFailure('CREATE_UNCONFIRMED')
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
        with self._operation_lock(run,Deadline(5)):
            self._recover_interrupted(run,cleanup)

    def _recover_interrupted(self, run, cleanup):
        row = self.row(run)
        if row['name'] != PREFIX + run or row['state'] != 'ACTIVE':
            raise RuntimeFailure('INVALID_RUN')
        if row['cleanup'] in ('DISPATCHING','UNCERTAIN'):
            raise RuntimeFailure('CREATE_UNCONFIRMED')
        def mark(c):
            changed = c.execute("UPDATE runtime_run SET state='CLEANUP_REQUIRED',outcome='INTERRUPTED',cleanup='REQUIRED' WHERE run_id=? AND state='ACTIVE'", (run,)).rowcount
            if changed != 1:
                raise RuntimeFailure('INVALID_RUN')
        self._tx(mark)
        self._retry_cleanup(run, cleanup)
