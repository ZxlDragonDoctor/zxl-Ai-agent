"""Decode the reviewed Temporal CLI JSON/plain observation contract, not business authorization."""
import base64
import binascii
import json

MAX_BYTES = 2 * 1024 * 1024


class CliPayloadError(ValueError):
    pass


def _fail():
    raise CliPayloadError('TEMPORAL_CLI_JSON_CONTRACT_INVALID')


def _pairs(items):
    result = {}
    for key, value in items:
        if key in result:
            _fail()
        result[key] = value
    return result


def _object(raw):
    try:
        if isinstance(raw, bytes):
            if len(raw) > MAX_BYTES:
                _fail()
            raw = raw.decode('utf-8')
        if not isinstance(raw, str) or len(raw) > MAX_BYTES or len(raw.encode('utf-8')) > MAX_BYTES:
            _fail()
        value = json.loads(raw, object_pairs_hook=_pairs, parse_constant=lambda _: _fail())
        if not isinstance(value, dict):
            _fail()
        return value
    except (ValueError, UnicodeError, TypeError, RecursionError):
        _fail()


def decode_json_payload(payload):
    """Require one canonical base64 UTF-8 JSON object with json/plain metadata."""
    if not isinstance(payload, dict) or set(payload) != {'metadata', 'data'}:
        _fail()
    if payload['metadata'] != {'encoding': 'anNvbi9wbGFpbg=='}:
        _fail()
    data = payload['data']
    if not isinstance(data, str) or len(data) > MAX_BYTES:
        _fail()
    try:
        raw = base64.b64decode(data, validate=True)
        if base64.b64encode(raw).decode('ascii') != data:
            _fail()
    except (ValueError, binascii.Error, UnicodeError):
        _fail()
    return _object(raw)


def decode_query_result(raw):
    """Accept the fixed raw Query envelope or explicit single-object shorthand."""
    document = _object(raw)
    if set(document) != {'queryResult'}:
        _fail()
    value = document['queryResult']
    if isinstance(value, dict) and 'payloads' in value:
        payloads = value['payloads']
        if set(value) != {'payloads'} or not isinstance(payloads, list) or len(payloads) != 1:
            _fail()
        return decode_json_payload(payloads[0])
    if isinstance(value, list):
        if len(value) != 1:
            _fail()
        value = value[0]
    if not isinstance(value, dict):
        _fail()
    return value
