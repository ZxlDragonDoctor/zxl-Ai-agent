import base64
import json
import unittest

from cli_json import CliPayloadError, decode_json_payload, decode_query_result


def payload(value):
    return {'metadata': {'encoding': 'anNvbi9wbGFpbg=='},
            'data': base64.b64encode(json.dumps(value, ensure_ascii=False).encode('utf-8')).decode('ascii')}


class CliJsonTest(unittest.TestCase):
    def test_actual_raw_query_shape_decodes_before_reading_state(self):
        raw = '{"queryResult":{"payloads":[{"metadata":{"encoding":"anNvbi9wbGFpbg=="},"data":"eyJzdGF0ZSI6IkRSQUZUSU5HIiwiZHJhZnQiOm51bGwsImRlYWRsaW5lQXQiOjE3OTczNTQxMDgzNTB9"}]}}'
        self.assertEqual(decode_query_result(raw), {'state': 'DRAFTING', 'draft': None, 'deadlineAt': 1797354108350})

    def test_utf8_snapshot_and_completion_payload(self):
        snapshot = {'state': 'WAITING_CONFIRMATION', 'draft': {'title': '等待审批'}, 'deadlineAt': 123}
        self.assertEqual(decode_query_result(json.dumps({'queryResult': {'payloads': [payload(snapshot)]}})), snapshot)
        self.assertEqual(decode_json_payload(payload({'state': 'SUCCEEDED', 'operationId': 'op-1'}))['state'], 'SUCCEEDED')

    def test_explicit_shorthand_object_or_single_object_list(self):
        snapshot = {'state': 'DRAFTING', 'draft': None, 'deadlineAt': 123}
        for value in (snapshot, [snapshot]):
            self.assertEqual(decode_query_result(json.dumps({'queryResult': value})), snapshot)

    def test_exactly_one_raw_payload_required(self):
        for value in ([], [payload({}), payload({})], 'wrong', None):
            with self.subTest(value=value), self.assertRaises(CliPayloadError):
                decode_query_result(json.dumps({'queryResult': {'payloads': value}}))

    def test_malformed_or_duplicate_json_rejected(self):
        for raw in ('{', '{"queryResult":{},"queryResult":{}}', 'null', '[]', '{}', '{"queryResult":{"state":NaN}}'):
            with self.subTest(raw=raw), self.assertRaises(CliPayloadError):
                decode_query_result(raw)
        value = payload({})
        value['data'] = base64.b64encode(b'{"state":"FAILED","state":"SUCCEEDED"}').decode('ascii')
        with self.assertRaises(CliPayloadError):
            decode_json_payload(value)

    def test_payload_encoding_and_canonical_base64_required(self):
        for value in ('!', 'e30', 'e30=\n', 'e30===', None, 1):
            item = payload({})
            item['data'] = value
            with self.subTest(value=value), self.assertRaises(CliPayloadError):
                decode_json_payload(item)
        for metadata in ({}, {'encoding': 'not-base64'}, {'encoding': 'YmluYXJ5L3BsYWlu'}, None):
            item = payload({})
            item['metadata'] = metadata
            with self.subTest(metadata=metadata), self.assertRaises(CliPayloadError):
                decode_json_payload(item)

    def test_query_result_must_be_one_object(self):
        for value in ([], [{}, {}], ['text'], 'text', 1, None):
            with self.subTest(value=value), self.assertRaises(CliPayloadError):
                decode_query_result(json.dumps({'queryResult': value}))
        with self.assertRaises(CliPayloadError):
            decode_query_result(json.dumps({'queryResult': {'payloads': [payload(['array'])]}}))

    def test_unexpected_raw_envelope_fields_rejected(self):
        item = payload({})
        item['extra'] = 'unreviewed'
        with self.assertRaises(CliPayloadError):
            decode_json_payload(item)
        with self.assertRaises(CliPayloadError):
            decode_query_result(json.dumps({'queryResult': {'payloads': [payload({})], 'state': 'SUCCEEDED'}}))

    def test_size_limit_applies_before_parsing(self):
        with self.assertRaises(CliPayloadError):
            decode_query_result(' ' * (2 * 1024 * 1024 + 1))
        item = payload({})
        item['data'] = 'A' * (2 * 1024 * 1024 + 1)
        with self.assertRaises(CliPayloadError):
            decode_json_payload(item)

    def test_errors_do_not_echo_source_and_bad_utf8_rejected(self):
        marker = 'PRIVATE_INPUT_DO_NOT_ECHO'
        with self.assertRaises(CliPayloadError) as error:
            decode_query_result(marker)
        self.assertNotIn(marker, str(error.exception))
        item = payload({})
        item['data'] = base64.b64encode(b'\xff').decode('ascii')
        with self.assertRaises(CliPayloadError):
            decode_json_payload(item)


if __name__ == '__main__':
    unittest.main()
