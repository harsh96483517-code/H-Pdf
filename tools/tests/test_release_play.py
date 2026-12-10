import base64
import json
import sys
import tempfile
import unittest
from pathlib import Path

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import play  # noqa: E402


def decode(part: str) -> bytes:
    return base64.urlsafe_b64decode(part + "=" * (-len(part) % 4))


def service_account_key() -> tuple[dict, rsa.RSAPrivateKey]:
    private_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    pem = private_key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                                    serialization.NoEncryption()).decode()
    return {"type": "service_account", "client_email": "release@example.iam.gserviceaccount.com",
            "private_key": pem, "private_key_id": "abc", "token_uri": "https://oauth2.googleapis.com/token"}, private_key


class AssertionTest(unittest.TestCase):
    def test_assertion_is_a_verifiable_rs256_token_for_the_requested_scopes(self):
        key, private_key = service_account_key()
        token = play.signed_assertion(key, [play.PUBLISHER_SCOPE, play.REPORTING_SCOPE], now=1000)
        header, claims, signature = token.split(".")
        self.assertEqual(json.loads(decode(header)), {"alg": "RS256", "typ": "JWT", "kid": "abc"})
        self.assertEqual(json.loads(decode(claims)), {
            "iss": key["client_email"], "scope": f"{play.PUBLISHER_SCOPE} {play.REPORTING_SCOPE}",
            "aud": key["token_uri"], "iat": 1000, "exp": 4600})
        private_key.public_key().verify(decode(signature), f"{header}.{claims}".encode(),
                                        padding.PKCS1v15(), hashes.SHA256())

    def test_key_that_is_not_a_service_account_is_refused(self):
        with self.assertRaises(play.PlayError):
            play.parse_key(json.dumps({"type": "authorized_user"}).encode())
        with self.assertRaises(play.PlayError):
            play.parse_key(b"not json")
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(play.PlayError):
                play.load_key(Path(directory) / "missing.enc")


class ReleaseBodyTest(unittest.TestCase):
    def test_staged_release(self):
        body = play.release_body("3.2.0", [2059, 1059], {"en-US": " Notes \n", "ar": "ملاحظات"}, 0.2)
        self.assertEqual(body, {
            "name": "3.2.0", "versionCodes": ["1059", "2059"], "status": "inProgress", "userFraction": 0.2,
            "releaseNotes": [{"language": "ar", "text": "ملاحظات"}, {"language": "en-US", "text": "Notes"}]})

    def test_full_release_and_bad_fraction(self):
        self.assertEqual(play.release_body("3.2.0", [59], {}, 1.0)["status"], "completed")
        self.assertNotIn("userFraction", play.release_body("3.2.0", [59], {}, None))
        with self.assertRaises(ValueError):
            play.release_body("3.2.0", [59], {}, 0)

    def test_track_description(self):
        track = {"track": "production", "releases": [
            {"name": "3.1.0", "status": "inProgress", "userFraction": 0.2, "versionCodes": ["2058"]}]}
        self.assertEqual(play.describe_track(track), ["production: 3.1.0 inProgress at 20%, version codes 2058"])
        self.assertEqual(play.describe_track({"track": "beta"}), ["beta: no releases"])


class FreshnessTest(unittest.TestCase):
    def test_daily_end_date_is_read_and_missing_daily_data_is_explained(self):
        from datetime import date
        freshness = {"freshnessInfo": {"freshnesses": [
            {"aggregationPeriod": "HOURLY", "latestEndTime": {"year": 2026, "month": 11, "day": 27, "hours": 3}},
            {"aggregationPeriod": "DAILY", "latestEndTime": {"year": 2026, "month": 11, "day": 25,
                                                             "timeZone": {"id": "America/Los_Angeles"}}}]}}
        self.assertEqual(play.daily_end(freshness), date(2026, 11, 25))
        self.assertIn("days before 2026-11-25", play.describe_freshness("crashRateMetricSet", freshness))
        hourly = {"freshnessInfo": {"freshnesses": [freshness["freshnessInfo"]["freshnesses"][0]]}}
        self.assertIsNone(play.daily_end(hourly))
        self.assertIn("['HOURLY']", play.describe_freshness("crashRateMetricSet", hourly))


if __name__ == "__main__":
    unittest.main()
