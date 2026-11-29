# Field photo fixtures for UC11 (#724): small real JPEGs with the EXIF a phone camera writes (GPS position and
# DateTimeOriginal, no time zone, as most phones). Regenerate with: python generate.py  (needs Pillow)
#
# The tests run with "now" = 2026-11-29 10:00 Vietnam time (03:00Z) and these plots:
#   POLYGON  square 108.1000..108.1012 E, 12.7000..12.7012 N (about 130 m a side)
#   POINT    108.0500 E, 12.6600 N, 1.5 ha declared -> radius sqrt(15000/pi) = 69.1 m, + 10 m tolerance
import math
import os

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
M_PER_DEG = 6378137 * math.pi / 180          # metres per degree of latitude on the platform's sphere
TAKEN = "2026:11:27 09:00:00"                 # two days before "now"


def dms(value):
    value = abs(value)
    degrees = int(value)
    minutes = int((value - degrees) * 60)
    seconds = round(((value - degrees) * 60 - minutes) * 60, 4)
    return (degrees, minutes, seconds)


def photo(name, lng=None, lat=None, taken=TAKEN, kind="JPEG"):
    image = Image.new("RGB", (16, 16), (70, 110, 50))
    exif = Image.Exif()
    exif[0x010F] = "AgriContract"        # Make
    exif[0x0110] = "Fixture camera"      # Model
    if taken is not None:
        exif.get_ifd(0x8769)[0x9003] = taken      # DateTimeOriginal, no offset
    if lat is not None:
        gps = exif.get_ifd(0x8825)
        gps[0x0001] = "N" if lat >= 0 else "S"
        gps[0x0002] = dms(lat)
        gps[0x0003] = "E" if lng >= 0 else "W"
        gps[0x0004] = dms(lng)
    image.save(os.path.join(HERE, name), kind, exif=exif)


east_edge = 108.1012
dlng_per_m = 1 / (M_PER_DEG * math.cos(math.radians(12.7006)))

photo("inside-polygon.jpg", 108.1006, 12.7006)
photo("8m-outside-polygon.jpg", east_edge + 8 * dlng_per_m, 12.7006)
photo("50m-outside-polygon.jpg", east_edge + 50 * dlng_per_m, 12.7006)
photo("no-gps.jpg")
photo("8-days-old.jpg", 108.1006, 12.7006, taken="2026:11:21 09:00:00")
photo("no-date.jpg", 108.1006, 12.7006, taken=None)
photo("60m-from-point.jpg", 108.05, 12.66 + 60 / M_PER_DEG)
photo("90m-from-point.jpg", 108.05, 12.66 + 90 / M_PER_DEG)
# not a JPEG, though its EXIF (an eXIf chunk) would pass every check: refused whatever Content-Type it is sent with
photo("inside-polygon-png.png", 108.1006, 12.7006, kind="PNG")
print("written to", HERE)
