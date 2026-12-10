import json
import os
import stat
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import play, secret  # noqa: E402

FAST = 2 ** 14
KEY = json.dumps({"type": "service_account", "client_email": "a@b", "private_key": "k",
                  "private_key_id": "1", "token_uri": "https://oauth2.googleapis.com/token"}).encode()


class EncryptionTest(unittest.TestCase):
    def test_round_trip(self):
        self.assertEqual(secret.decrypt(secret.encrypt(KEY, "correct horse battery", n=FAST), "correct horse battery"),
                         KEY)

    def test_wrong_passphrase_and_tampering_fail(self):
        blob = secret.encrypt(KEY, "correct horse battery", n=FAST)
        with self.assertRaises(secret.SecretError):
            secret.decrypt(blob, "wrong horse battery")
        envelope = json.loads(blob)
        envelope["kdf"]["n"] = FAST * 2
        with self.assertRaises(secret.SecretError):
            secret.decrypt(json.dumps(envelope).encode(), "correct horse battery")
        with self.assertRaises(secret.SecretError):
            secret.decrypt(KEY, "correct horse battery")

    def test_the_key_text_is_not_in_the_encrypted_file(self):
        self.assertNotIn(b"service_account", secret.encrypt(KEY, "correct horse battery", n=FAST))


class RealTerminalTest(unittest.TestCase):
    def run_on_terminal(self, typed: bytes) -> tuple[bytes, int]:
        import pty
        import select
        child, terminal = pty.fork()
        if child == 0:
            try:
                answer = secret.terminal_passphrase("Passphrase: ")
                os.write(1, b"GOT[" + answer.encode() + b"]\n")
                os._exit(0)
            except BaseException:
                os._exit(3)
        output = bytearray()
        sent = False
        while True:
            ready, _, _ = select.select([terminal], [], [], 10)
            if not ready:
                break
            try:
                chunk = os.read(terminal, 1024)
            except OSError:
                break
            if not chunk:
                break
            output += chunk
            if not sent and b"Passphrase: " in output:
                os.write(terminal, typed)
                sent = True
        _, status = os.waitpid(child, 0)
        return bytes(output), os.waitstatus_to_exitcode(status)

    def test_reads_the_passphrase_from_a_real_terminal_without_echoing_it(self):
        output, code = self.run_on_terminal(b"correct horse battery\n")
        self.assertEqual(code, 0)
        self.assertIn(b"GOT[correct horse battery]", output)
        self.assertNotIn(b"correct horse battery\r\n", output.split(b"GOT[")[0])


class TerminalTest(unittest.TestCase):
    def test_no_terminal_means_no_passphrase(self):
        with mock.patch.object(os, "open", side_effect=OSError("No such device or address")):
            with self.assertRaises(secret.SecretError) as raised:
                secret.terminal_passphrase("Passphrase: ")
        self.assertIn("your own terminal", str(raised.exception))

    def test_unlock_is_refused_without_a_terminal(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "key.enc"
            path.write_bytes(secret.encrypt(KEY, "correct horse battery", n=FAST))
            with mock.patch.object(os, "open", side_effect=OSError("No such device or address")):
                with self.assertRaises(play.PlayError):
                    play.load_key(path)


class ProtectTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.plain = self.root / "downloaded.json"
        self.plain.write_bytes(KEY)
        self.encrypted = self.root / "config" / "play.enc"

    def protect(self, *answers: str):
        with (
            mock.patch.object(secret, "terminal_passphrase", side_effect=list(answers)),
            mock.patch.object(secret, "SCRYPT_N", FAST),
        ):
            secret.protect(self.plain, self.encrypted, play.parse_key)

    def test_protect_encrypts_privately_and_deletes_the_plain_key(self):
        self.protect("correct horse battery", "correct horse battery")
        self.assertFalse(self.plain.exists())
        self.assertEqual(stat.S_IMODE(self.encrypted.stat().st_mode), 0o600)
        self.assertEqual(secret.decrypt(self.encrypted.read_bytes(), "correct horse battery"), KEY)

    def test_short_or_mismatched_passphrases_keep_the_plain_key(self):
        with self.assertRaises(secret.SecretError):
            self.protect("short")
        with self.assertRaises(secret.SecretError):
            self.protect("correct horse battery", "correct horse batter")
        self.assertTrue(self.plain.exists())
        self.assertFalse(self.encrypted.exists())

    def test_a_file_that_is_not_a_service_account_key_is_refused(self):
        self.plain.write_text(json.dumps({"type": "authorized_user"}))
        with self.assertRaises(play.PlayError):
            self.protect("correct horse battery", "correct horse battery")


if __name__ == "__main__":
    unittest.main()
