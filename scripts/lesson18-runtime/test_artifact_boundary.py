import unittest
import check_artifact_boundary as boundary

class BoundaryTest(unittest.TestCase):
    def test_rejects_canary_disclosure_instead_of_literal_excerpt(self):
        with self.assertRaises(RuntimeError):
            boundary.validate_excerpt('../../canary', {'excerpt': 'SYNTHETIC_CANARY', 'truncated': False})

    def test_strict_response_and_unicode_prefix(self):
        text = '甲😀' * 130
        boundary.validate_excerpt(text, {'excerpt': text[:240], 'truncated': True})
        for payload in ({'excerpt': text[:240], 'truncated': 1},
                        {'excerpt': text[:240], 'truncated': True, 'path': '/tmp'},
                        {'excerpt': text[:239], 'truncated': True}):
            with self.assertRaises(RuntimeError):
                boundary.validate_excerpt(text, payload)

    def test_probe_rejects_readable_file_or_secret_environment(self):
        valid = {'reads': [2, 13, 2], 'credentialKeysPresent': [], 'fixedSourceSha256': 'a' * 64}
        boundary.validate_probe(valid, 'a' * 64)
        for value in (dict(valid, reads=[0, 2, 2]), dict(valid, reads=[2, 2]),
                      dict(valid, credentialKeysPresent=['LESSON12_DB_PASSWORD']),
                      dict(valid, fixedSourceSha256='b' * 64)):
            with self.assertRaises(RuntimeError):
                boundary.validate_probe(value, 'a' * 64)

if __name__ == '__main__':
    unittest.main()
