import json
import tempfile
import unittest
from pathlib import Path

from PIL import Image
from import_pack import install


class PackTests(unittest.TestCase):
    def test_animation_timing(self):
        for extension in ('webp', 'avif', 'png'):
            with self.subTest(format=extension), tempfile.TemporaryDirectory() as tmp:
                source = Path(tmp) / 'source'
                dest = Path(tmp) / 'installed'
                (source / 'capes').mkdir(parents=True)
                first = Image.new('RGBA', (64, 32), 'red')
                second = Image.new('RGBA', (64, 32), 'blue')
                first.save(source / 'capes' / ('test.' + extension), save_all=True,
                           append_images=[second], duration=[40, 160], loop=0)
                self.assertEqual(install(source, dest), 1)
                entry = json.loads((dest / 'catalog.json').read_text())[0]
                self.assertEqual(entry['durations'], [40, 160])
                with Image.open(dest / 'capes/test.png') as strip:
                    self.assertEqual(strip.size, (64, 64))
                    self.assertGreater(strip.getpixel((0, 0))[0], 200)
                    self.assertGreater(strip.getpixel((0, 32))[2], 200)

    def test_invalid_pack_preserves_previous_files(self):
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / 'source'
            dest = Path(tmp) / 'installed'
            (source / 'capes').mkdir(parents=True)
            file = source / 'capes/a.png'
            Image.new('RGBA', (64, 32), 'red').save(file)
            install(source, dest)
            before = (dest / 'capes/a.png').read_bytes()
            Image.new('RGBA', (64, 32), 'blue').save(file)
            Image.new('RGBA', (16, 16)).save(source / 'capes/b.png')
            with self.assertRaises(ValueError):
                install(source, dest)
            self.assertEqual((dest / 'capes/a.png').read_bytes(), before)


if __name__ == '__main__':
    unittest.main()
