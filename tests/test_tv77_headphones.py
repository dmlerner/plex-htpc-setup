"""Unit tests for tools/tv77-headphones (pure logic, no adb). Run: python3 -m unittest tests/test_tv77_headphones.py"""
import importlib.machinery
import importlib.util
import os
import unittest

_path = os.path.join(os.path.dirname(__file__), "..", "tools", "tv77-headphones")
_loader = importlib.machinery.SourceFileLoader("tv77hp", _path)
_spec = importlib.util.spec_from_loader("tv77hp", _loader)
hp = importlib.util.module_from_spec(_spec)
_loader.exec_module(hp)

LIST = """mWakefulness=Awake
1
02:00:00:00:00:02\t0\t1f00\tBose QC Ultra 2 HP
02:00:00:00:00:03\t0\t400\tLE_WH-1000XM2
02:00:00:00:00:04\t{xm6}\t400\tWH-1000XM6
02:00:00:00:00:05\t1\t500\tChromecast Remote
"""


def probe(xm6=0, awake=True, playing=True):
    out = LIST.format(xm6=xm6)
    if not awake:
        out = out.replace("Awake", "Asleep")
    if not playing:
        out = out.replace("\n1\n", "\n0\n")
    return hp.parse_probe(out)


class T(unittest.TestCase):
    def test_parse(self):
        p = probe()
        self.assertTrue(p.awake and p.playing)
        self.assertEqual(len(p.devices), 4)
        self.assertEqual(p.devices[0].major, 0x1F00)
        self.assertTrue(p.devices[3].connected)
        self.assertTrue(hp.parse_probe("mWakefulness=Awake\r\n0\r\nNODEX\r\n").nodex)

    def test_connects_all_headphones_not_remote(self):
        b = hp.Brain(retry=30, gap=600, fresh=True)
        self.assertEqual(b.tick(probe(), [], 0), ["02:00:00:00:00:02", "02:00:00:00:00:03", "02:00:00:00:00:04"])

    def test_retry_spacing(self):
        b = hp.Brain(retry=30, gap=600, fresh=True)
        b.tick(probe(), [], 0)
        self.assertEqual(b.tick(probe(), [], 15), [])
        self.assertEqual(len(b.tick(probe(), [], 31)), 3)

    def test_nothing_when_idle_or_asleep_or_connected(self):
        b = hp.Brain(fresh=True)
        self.assertEqual(b.tick(probe(playing=False), [], 0), [])
        self.assertEqual(b.tick(probe(awake=False), [], 100), [])
        self.assertEqual(b.tick(probe(xm6=1), [], 200), [])

    def test_skip_list(self):
        b = hp.Brain(fresh=True)
        self.assertEqual(b.tick(probe(), ["xm2", "bose"], 0), ["02:00:00:00:00:04"])

    def test_hold_after_disconnect_lasts_the_session(self):
        b = hp.Brain(retry=30, gap=600, fresh=True)
        b.tick(probe(xm6=1), [], 0)
        self.assertEqual(b.tick(probe(xm6=0), [], 15), ["02:00:00:00:00:02", "02:00:00:00:00:03"])
        b.tick(probe(), [], 500)
        self.assertNotIn("02:00:00:00:00:04", b.tick(probe(), [], 1000))       # still playing: same session
        b.tick(probe(playing=False), [], 1015)                                  # a 5-min pause: same session
        self.assertNotIn("02:00:00:00:00:04", b.tick(probe(), [], 1315))
        b.tick(probe(awake=False), [], 1330)                                    # TV off 20 min: new session
        self.assertIn("02:00:00:00:00:04", b.tick(probe(), [], 2530))

    def test_logs_a_pair_joining_by_itself(self):
        b = hp.Brain(retry=30, gap=600, fresh=True)
        b.tick(probe(xm6=0, playing=False), [], 0)
        self.assertEqual(b.note, "")
        b.tick(probe(xm6=1), [], 15)                                            # rejoined on its own as play starts
        self.assertEqual(b.note, "connected: WH-1000XM6 (awake=True playing=True); new viewing session")
        b.tick(probe(xm6=1), [], 30)
        self.assertEqual(b.note, "")                                            # once, not every tick

    def test_disconnect_while_idle_is_not_held(self):
        b = hp.Brain(retry=30, gap=600, fresh=True)
        b.tick(probe(xm6=1, playing=False), [], 0)
        b.tick(probe(playing=False), [], 15)
        self.assertIn("02:00:00:00:00:04", b.tick(probe(), [], 30))

    def test_started_mid_show_grabs_nothing_until_next_session(self):
        b = hp.Brain(retry=30, gap=600)
        self.assertEqual(b.tick(probe(), [], 0), [])
        self.assertEqual(b.tick(probe(), [], 100), [])
        b.tick(probe(awake=False), [], 200)
        self.assertEqual(len(b.tick(probe(), [], 900)), 3)

    def test_started_while_idle_works_normally(self):
        b = hp.Brain(retry=30, gap=600)
        b.tick(probe(playing=False), [], 0)
        self.assertEqual(len(b.tick(probe(), [], 15)), 3)


A2DP_OUT = """  Counts (flushed/dropped/dropouts)                       : 0 / 0 / 0
  Counts (underflow)                                      : 51
  Dequeue overdue scheduling time in ms (total/max/ave)   : 53667 / 68 / 0
  Current Codec: SBC
  Packet counts (expected/dropped)                        : 115500 / 48
"""


class A2dp(unittest.TestCase):
    def test_parse(self):
        self.assertEqual(hp.parse_a2dp(A2DP_OUT), {"underflow": 51, "dropped": 48, "packets": 115500,
                                                   "txq": 0, "stall_ms": 68, "codec": "SBC"})

    def test_glitch_line_only_on_increase(self):
        a = hp.parse_a2dp(A2DP_OUT)
        self.assertEqual(hp.a2dp_glitches(a, dict(a, packets=116000)), "")
        self.assertEqual(hp.a2dp_glitches({}, a), "")
        line = hp.a2dp_glitches(a, dict(a, packets=116000, underflow=53, stall_ms=199))
        self.assertIn("underflow+2", line)
        self.assertIn("199 ms", line)
        self.assertNotIn("dropped", line)

    def test_counter_reset_is_quiet(self):
        a = hp.parse_a2dp(A2DP_OUT)
        self.assertEqual(hp.a2dp_glitches(a, dict(a, packets=10, underflow=0)), "")


if __name__ == "__main__":
    unittest.main()


def test_light_probe_matches_masked_addresses():
    import importlib.machinery, importlib.util, os
    path = os.path.join(os.path.dirname(__file__), "..", "tools", "tv77-headphones")
    loader = importlib.machinery.SourceFileLoader("tv77hp", path)
    m = importlib.util.module_from_spec(importlib.util.spec_from_loader("tv77hp", loader)); loader.exec_module(m)
    known = (m.Dev("02:00:00:00:00:04", False, 0x400, "WH-1000XM6"), m.Dev("F2:1F:39:14:5A", False, 0x400, "Bose"))
    out = ("mWakefulness=Awake\n1\n  === A2dpStateMachine for XX:XX:XX:XX:CF:04 (Active) ===\n"
           "    mConnectionState: CONNECTED, mLastConnectionState: CONNECTING\n"
           "  === A2dpStateMachine for XX:XX:XX:XX:5A:5A ===\n    mConnectionState: DISCONNECTED, x\n")
    p = m.parse_probe(out, known)
    assert p.awake and p.playing and [d.connected for d in p.devices] == [True, False]
