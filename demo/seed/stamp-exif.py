#!/usr/bin/env python3
"""Copies a JPEG and stamps the EXIF a field photo needs (UC11, FieldPhotoCheck): GPS position and capture time.
   python3 stamp-exif.py <in.jpg> <out.jpg> <latitude> <longitude> [YYYY:MM:DD HH:MM:SS]   (default: now, Vietnam)
The upload is refused unless the photo was taken within 7 days, inside the plot, so stamp it shortly before the demo."""
import sys
from datetime import datetime, timedelta, timezone
from fractions import Fraction
from PIL import Image


def dms(value):
    value = abs(value)
    degrees = int(value)
    minutes = int((value - degrees) * 60)
    seconds = Fraction((value - degrees - minutes / 60) * 3600).limit_denominator(10000)
    return (Fraction(degrees), Fraction(minutes), seconds)


def main():
    source, target, lat, lon = sys.argv[1], sys.argv[2], float(sys.argv[3]), float(sys.argv[4])
    taken = sys.argv[5] if len(sys.argv) > 5 else \
        datetime.now(timezone(timedelta(hours=7))).strftime("%Y:%m:%d %H:%M:%S")
    image = Image.open(source)
    exif = image.getexif()
    exif[0x010F] = "AgriContract demo"         # Make
    exif[0x0132] = taken                         # DateTime
    sub = exif.get_ifd(0x8769)
    sub[0x9003] = taken                          # DateTimeOriginal
    sub[0x9004] = taken                          # DateTimeDigitized
    gps = exif.get_ifd(0x8825)
    gps[0x0000] = b"\x02\x03\x00\x00"            # GPSVersionID
    gps[0x0001] = "N" if lat >= 0 else "S"
    gps[0x0002] = dms(lat)
    gps[0x0003] = "E" if lon >= 0 else "W"
    gps[0x0004] = dms(lon)
    image.save(target, "JPEG", quality=90, exif=exif)


if __name__ == "__main__":
    main()
