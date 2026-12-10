import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import play, rollout  # noqa: E402
from releasing.rollout import Rate  # noqa: E402


def row(code: int, rate: float, users: int, metric: str = "userPerceivedCrashRate") -> dict:
    return {"dimensions": [{"dimension": "versionCode", "int64Value": str(code)}],
            "metrics": [{"metric": metric, "decimalValue": {"value": str(rate)}},
                        {"metric": "distinctUsers", "decimalValue": {"value": str(users)}}]}


class RatesTest(unittest.TestCase):
    def test_days_and_abis_combine_weighted_by_users(self):
        rates = rollout.weighted_rates([row(2059, 0.01, 100), row(2059, 0.0, 300), row(1059, 0.02, 100)],
                                       "userPerceivedCrashRate")
        self.assertAlmostEqual(rates[2059].rate, 0.0025)
        self.assertEqual(rates[2059].users, 400)
        new = rollout.combined(rates, rollout.version_codes(59))
        self.assertAlmostEqual(new.rate, (0.01 * 100 + 0.02 * 100) / 500)
        self.assertEqual(rollout.combined(rates, rollout.version_codes(58)), Rate(None, 0))

    def test_rows_without_users_are_ignored(self):
        self.assertEqual(rollout.weighted_rates([row(2059, 0.5, 0)], "userPerceivedCrashRate"), {})


class DecisionTest(unittest.TestCase):
    def test_low_rate_passes(self):
        self.assertEqual(rollout.decide("crash", Rate(0.002, 500), Rate(0.0015, 9000), 0.0109), [])

    def test_no_data_over_limit_and_much_worse_than_before_hold(self):
        self.assertEqual(len(rollout.decide("crash", Rate(None, 0), Rate(0.001, 10), 0.0109)), 1)
        self.assertEqual(len(rollout.decide("crash", Rate(0.02, 500), Rate(None, 0), 0.0109)), 1)
        self.assertEqual(len(rollout.decide("crash", Rate(0.005, 500), Rate(0.001, 9000), 0.0109)), 1)


class TrackTest(unittest.TestCase):
    old = {"name": "3.1.0", "status": "completed", "versionCodes": ["2058"]}

    def test_staged_release_keeps_the_completed_one_for_everyone_else(self):
        new = play.release_body("3.2.0", [2059], {}, 0.2)
        self.assertEqual(play.track_releases({"releases": [self.old]}, new), [self.old, new])

    def test_full_release_replaces_the_completed_one(self):
        staged = {"name": "3.2.0", "status": "inProgress", "userFraction": 0.2, "versionCodes": ["2059"]}
        completed = {"name": "3.2.0", "status": "completed", "versionCodes": ["2059"]}
        self.assertEqual(play.track_releases({"releases": [self.old, staged]}, completed), [completed])

    def test_full_release_replaces_an_older_staged_release(self):
        staged = {"name": "3.2.0", "status": "inProgress", "userFraction": 0.2, "versionCodes": ["2059"]}
        new = play.release_body("3.2.1", [2060], {}, 1.0)
        self.assertEqual(play.track_releases({"releases": [self.old, staged]}, new), [new])


class StatusTest(unittest.TestCase):
    def test_an_unchecked_channel_does_not_fail_the_status(self):
        from releasing.stores import Channel, all_current
        channels = [Channel("F-Droid", "3.2.0", ""), Channel("Play", None, "not checked", checked=False)]
        self.assertTrue(all_current(channels, "3.2.0"))
        self.assertFalse(all_current(channels + [Channel("IzzyOnDroid", "3.1.0", "")], "3.2.0"))


class SizeTest(unittest.TestCase):
    def test_size_within_tolerance_passes_and_outside_fails(self):
        from releasing import gate
        self.assertEqual(gate.size_problems(10_116_560, 8_952_640, "V3.1.0"), [])
        self.assertEqual(len(gate.size_problems(10_400_000, 8_952_640, "V3.1.0")), 1)
        self.assertEqual(len(gate.size_problems(7_000_000, 8_952_640, "V3.1.0")), 1)


if __name__ == "__main__":
    unittest.main()
