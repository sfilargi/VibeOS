#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Verify VibeOSMacanCarrierConfigRes (unchanged AOSP CarrierConfig + macan RRO)
# against all 677 carriers in the verified stock images (see ../README).
#   ./vos shell vendor/vibeos/devices/macan/carrierconfig/tests/run.sh
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
exec python3 -I "$here/verify_against_stock.py"
