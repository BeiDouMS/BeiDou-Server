"""Offline integrity checks for local 083 CPU assignment receipts."""
import unittest

from verify_observers import verify_placement


class PlacementTest(unittest.TestCase):
    def setUp(self):
        self.result = dict(server="100", client="101", authPid="102", localAuth="false", authStarts="1",
                           authReplies="1000", approved="1000", peakWorkers="3", limit="3", workerReadyMs="36.7")
        self.records = [dict(phase=p, workerPid="102", gameMask=str(g), authMask=str(a), clientMask=str(c))
                        for p, g, a, c in (("LOGIN", 1, 14, 16), ("FIELD", 1, 14, 16),
                                           ("COMBAT", 3, 4, 24), ("END", 3, 4, 24))]

    def test_complete(self):
        verify_placement(self.result, self.records)
        for r in self.records:
            r["clientMask"] = str(int(r["clientMask"]) - (1 << 63))
        verify_placement(self.result, self.records)

    def test_early_release(self):
        result = {**self.result, "authDrainMs": "21234"}
        drained = {**self.records[0], "phase": "DRAIN", "gameMask": "3", "authMask": "12"}
        early = [self.records[0], drained, {**self.records[2], "phase": "FIELD"}, *self.records[2:]]
        verify_placement(result, early)
        with self.assertRaises(ValueError):
            verify_placement(result, self.records)
        with self.assertRaises(ValueError):
            verify_placement(result, [early[0], {**drained, "authMask": "4"}, *early[2:]])

    def test_missing_or_inconsistent(self):
        with self.assertRaises(ValueError):
            verify_placement(self.result, self.records[:-1])
        with self.assertRaises(ValueError):
            verify_placement(self.result, self.records[:2] + [
                {**r, "gameMask": "24", "clientMask": "3"} for r in self.records[2:]])
        for key, value in (("authStarts", "2"), ("client", "100"), ("authReplies", "999"),
                           ("limit", "4"), ("workerReadyMs", "nan")):
            with self.subTest(key=key), self.assertRaises(ValueError):
                verify_placement({**self.result, key: value}, self.records)
        for key, value in (("workerPid", "103"), ("phase", "END"), ("gameMask", "7"),
                           ("authMask", "0"), ("clientMask", "56"), ("gameMask", str(1 << 64))):
            with self.subTest(key=key), self.assertRaises(ValueError):
                verify_placement(self.result, [*self.records[:2], *[{**r, key: value} for r in self.records[2:]]])


if __name__ == "__main__":
    unittest.main()
