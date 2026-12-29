import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from downloader import format_size

class SizeFormatTests(unittest.TestCase):
    def test_bytes(self): self.assertEqual(format_size(0), '0 Б')
    def test_kilobytes(self): self.assertEqual(format_size(1024), '1.00 КБ')
    def test_megabytes(self): self.assertEqual(format_size(1048576), '1.00 МБ')
    def test_gigabytes(self): self.assertEqual(format_size(2640.7 * 1048576), '2.58 ГБ')
    def test_terabytes(self): self.assertEqual(format_size(1 << 40), '1.00 ТБ')
