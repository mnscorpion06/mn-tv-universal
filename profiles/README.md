# TV Model Configuration Profiles

Each `.conf` file in this folder defines a model- and chipset-aware configuration profile used automatically by `configure_tv.sh` and `configure_tv.ps1`.

## Available Profiles

| Profile | Target Devices | Stock Launcher Safety |
| --- | --- | --- |
| `rockchip-aosp.conf` | Rockchip RK3566 / RK3568 / RK3588 / RK3318, MASTERPRO, H96, X96, T95 | Kept enabled + Accessibility takeover |
| `amlogic-aosp.conf` | Amlogic S905X3 / S905X4 / S922X, Mecool, Tanix, Ugoos, Beelink | Kept enabled + Accessibility takeover |
| `allwinner-aosp.conf` | Allwinner H616 / H618 / H313 / H6 TV boxes | Kept enabled + low-RAM tuning |
| `google-tv.conf` | Chromecast w/ Google TV, Google TV Streamer, Onn 4K / Pro | Kept enabled + safe ad-row debloat |
| `android-tv.conf` | Nvidia Shield TV, Xiaomi Mi Box / TV Stick, standard Android TV | Kept enabled + safe ad-row debloat |
| `oem-smart-tv.conf` | Sony Bravia, TCL, Hisense, Philips, Panasonic, Sharp Smart TVs | Strict HDMI / tuner / remote guardrails |
| `fire-tv.conf` | Amazon Fire TV Stick / 4K / Max / Cube | Non-destructive FireOS-safe rules |
| `generic-safe.conf` | Any unrecognized Android TV / AOSP box | Ultra-safe minimal fallback |

## Adding Your TV Model

1. Copy `generic-safe.conf` to `<brand-or-chipset>.conf`.
2. Add lowercase substrings from `getprop ro.product.manufacturer`, `getprop ro.hardware`, or the active Home launcher package to `MATCH_MANUFACTURERS`, `MATCH_HARDWARE`, and `MATCH_LAUNCHERS`.
3. Put **only** safe, user-reversible packages in `DISABLE_PACKAGES` and always list critical input/remote/launcher packages in `PROTECT_PACKAGES`.
4. Test with `--dry-run` (or `-DryRun` on Windows) before opening a Pull Request!
