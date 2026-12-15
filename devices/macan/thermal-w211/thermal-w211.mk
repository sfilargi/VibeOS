# SPDX-License-Identifier: Apache-2.0
# Oplus thermal policy service (IOplusThermalService) and thermal broadcasts (W2.11).
# See thermal-w211/README.

PRODUCT_PACKAGES += VibeOSOplusThermalPermissions

# Attach the android.os.IOplusThermalService binder extension to AOSP
# ThermalManagerService so stock horae's shell-temperature status model drives
# AOSP thermal status and DisplayDeviceConfig <thermalThrottling> (W5.29).
PRODUCT_PRODUCT_PROPERTIES += ro.vibeos.thermal.oplus_extension=true
