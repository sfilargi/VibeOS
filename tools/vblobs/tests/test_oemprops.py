# SPDX-License-Identifier: Apache-2.0
import unittest

from vblobs.vendors.oplus.oemprops import select, with_extra


class Select(unittest.TestCase):
    def test_radio_keys_first_definition_wins(self):
        got = select([
            ("my_manifest", "ro.build.oplus_nv_id=10100001\nro.product.name=x\n"),
            ("my_product", "# c\nro.vendor.oplus.radio.esim.feature=2\nro.telephony.default_network=26,26\n"),
            ("my_region", "ro.telephony.default_network=26,22\nro.vendor.oplus.regionmark=US\n"),
            ("my_engineering", "persist.vendor.oplus.radio.x = y\n"),
        ])
        self.assertEqual(got, [
            ("my_manifest", "ro.build.oplus_nv_id", "10100001"),
            ("my_product", "ro.vendor.oplus.radio.esim.feature", "2"),
            ("my_product", "ro.telephony.default_network", "26,26"),
            ("my_region", "ro.vendor.oplus.regionmark", "US"),
            ("my_engineering", "persist.vendor.oplus.radio.x", "y"),
        ])


class Extra(unittest.TestCase):
    def test_extra_added_radio_wins(self):
        chosen = [("my_product", "persist.vendor.radio.poweron_opt", "0")]
        got = with_extra(chosen, {"persist.vendor.radio.poweron_opt": "1",
                                  "persist.vendor.bluetooth.modem_nv_support": "true"})
        self.assertEqual(got, [("my_product", "persist.vendor.radio.poweron_opt", "0"),
                               ("extra", "persist.vendor.bluetooth.modem_nv_support", "true")])

    def test_missing_extra_key_fails(self):
        self.assertIsNone(with_extra([], {"ro.vendor.oplus.nwopt": None}))


if __name__ == "__main__":
    unittest.main()
