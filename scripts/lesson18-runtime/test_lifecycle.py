import os
from pathlib import Path
import tempfile
import time
import unittest
from unittest.mock import patch

import run_excerpt
from test_runtime import result, inspect_result


class LifecycleRegressionTest(unittest.TestCase):
    def exercise(self, *, slow_phases=False, late_output=False, leftover=False):
        image = 'sha256:' + 'a' * 64
        def cli(*args, **kwargs):
            if slow_phases and args[0] != 'rm':
                time.sleep(.02)
            if args[:2] == ('image', 'inspect'):
                return result(image.encode())
            if args[:2] == ('container', 'inspect'):
                return inspect_result(image)
            if args[:2] == ('container', 'ls'):
                return result(b'owned-container-still-present' if leftover else b'')
            return result()
        def attach(*args, **kwargs):
            if late_output:
                time.sleep(.06)
            return b'{"excerpt":"safe","truncated":false}'
        with tempfile.TemporaryDirectory() as tmp:
            with patch.dict(os.environ, {'LESSON18_RUNTIME_DB': str(Path(tmp, 'control.sqlite3').resolve())}):
                with patch.object(run_excerpt, 'TIMEOUT', .04), patch.object(run_excerpt, 'docker', side_effect=cli), patch.object(run_excerpt, 'attach_worker', side_effect=attach):
                    return run_excerpt.run_excerpt(b'safe')

    def test_all_phases_share_one_original_deadline(self):
        with self.assertRaises(RuntimeError):
            self.exercise(slow_phases=True)

    def test_late_output_cannot_publish_success(self):
        with self.assertRaises(RuntimeError):
            self.exercise(late_output=True)

    def test_rm_acknowledgement_without_absence_is_not_cleanup(self):
        with self.assertRaises(RuntimeError):
            self.exercise(leftover=True)


if __name__ == '__main__':
    unittest.main()
