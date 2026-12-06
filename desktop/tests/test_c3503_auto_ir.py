"""Fast checks for the C3503 family's best-effort IR coding default."""
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src"))

import dump_catalog
import chips
from simulator import AliMipsSimulator, flash_size_for


REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
C3503_DUMP = os.path.join(REPO, "dumps", "dump202611220911.abs")


@unittest.skipUnless(os.path.isfile(C3503_DUMP), "C3503 firmware dump is not present")
class C3503AutoIrTests(unittest.TestCase):
    def make_sim(self):
        sim = AliMipsSimulator(rom_size=flash_size_for(C3503_DUMP), log_handler=lambda _m: None)
        sim.setSPIDump(False)
        sim.setI2CDump(False)
        sim.setUartHandler(lambda _c: None)
        return sim

    def test_sidecarless_c3503_defaults_to_ext00(self):
        dump_catalog.set_override(C3503_DUMP, False)
        try:
            sim = self.make_sim()
            sim.loadFile(C3503_DUMP)
            self.assertIs(type(sim.chip), chips.C3503)
            self.assertEqual(sim.chip.chip_id, 0x3503)
            self.assertEqual(sim.ir_coding, "ext00")
            self.assertTrue(sim._ir_coding_c3503_default)
        finally:
            dump_catalog.set_override(C3503_DUMP, None)

    def test_explicit_sidecar_coding_wins(self):
        dump_catalog.set_override(C3503_DUMP, {"device": {"irCoding": "nec"}})
        try:
            sim = self.make_sim()
            sim.loadFile(C3503_DUMP)
            self.assertEqual(sim.ir_coding, "nec")
            self.assertFalse(sim._ir_coding_c3503_default)
        finally:
            dump_catalog.set_override(C3503_DUMP, None)


if __name__ == "__main__":
    unittest.main()
