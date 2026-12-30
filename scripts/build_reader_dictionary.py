"""Build the reader dictionaries offline (Python 3.11+, standard library).

Use the downloads in app/src/main/assets/dictionary/NOTICE.txt with the names
in SOURCES below. No downloads or preprocessing during Gradle builds.
"""
import argparse
from collections import defaultdict
import gzip
import hashlib
import json
from pathlib import Path
import re
import struct
from zipfile import ZipFile


ASSETS = Path(__file__).resolve().parents[1] / 'app/src/main/assets/dictionary'
SUPPLEMENT = Path(__file__).with_name('reader_dictionary_supplement.tsv')
BUCKETS = 1024
HAN = re.compile(r'[\u3400-\u9fff\U00020000-\U000323af]{1,16}')
SOURCES = {
    'zh-extract.jsonl.gz': '30f175aa641b204c43755e942a6e97d38cf5e93d7815ce1e2475e68c068b82c0',
    'opencc_python_reimplemented-0.1.7-py2.py3-none-any.whl': '41b3b92943c7bed291f448e9c7fad4b577c8c2eae30fcfe5a74edf8818493aa6',
    'Unihan.zip': 'f7a48b2b545acfaa77b2d607ae28747404ce02baefee16396c5d2d7a8ef34b5e',
}


def pack(name, records):
    # Relative block offsets followed by independent gzip members. Each lookup
    # inflates one bucket. Keys precede JSON so unmatched rows need no parsing.
    blocks = [bytearray() for _ in range(BUCKETS)]
    for key, record in sorted(records.items()):
        bucket = 0
        for char in key:
            bucket = (31 * bucket + ord(char)) % BUCKETS
        value = json.dumps(record, ensure_ascii=False, separators=(',', ':'))
        blocks[bucket].extend(f'{key}\t{value}\n'.encode())
    data = bytearray()
    offsets = [0]
    for block in blocks:
        data.extend(gzip.compress(bytes(block), compresslevel=9, mtime=0))
        offsets.append(len(data))
    path = ASSETS / (name + '.lwd')
    path.write_bytes(struct.pack(f'>{BUCKETS + 1}I', *offsets) + data)
    print(name, len(records), 'keys,', path.stat().st_size, 'bytes', flush=True)


def converter(mappings):
    phrases = sorted((s for s in mappings if len(s) > 1), key=len, reverse=True)
    pattern = re.compile('|'.join(map(re.escape, phrases)) + '|[' + re.escape(''.join(
        s for s in mappings if len(s) == 1)) + ']')
    def simplify(text):
        # The qián reading (乾坤, 乾隆) also exists in simplified Chinese.
        if text == '乾':
            return text
        # OpenCC phrase rules can expose a second traditional character after
        # the first pass. Repeat until stable so the displayed dictionary data
        # stays simplified even for overlapping phrase rules.
        for _ in range(4):
            converted = pattern.sub(lambda m: mappings[m[0]], text)
            if converted == text:
                break
            text = converted
        return text
    return simplify


def conversion_table(archive):
    def table(name):
        lines = archive.read('opencc/dictionary/' + name + '.txt').decode().splitlines()
        return {key: values.split()[0] for key, values in (s.split('\t') for s in lines)}
    mappings = table('TSCharacters') | table('TSPhrases') | {'暱': '昵'}
    # The traditional particle 著 is 着, but the character in 名著、著名、著作 stays 著.
    for phrase in ('跟著 随著 沿著 顺著 穿著 衣著 执著 附著 沉著 活著 睡著 朝著 趁著 '
                   '接著 靠著 对著 拿著 坐著 抱著 绕著 带著 藏著 站著 躺著 走著 看著 '
                   '望著 说著 盯著 眯著 瞧著 听著 想著 笑著 哭著 记著 试著 意味著 '
                   '这么著 怎么著 不著 得著 硬著 连著 倒著 披著 本著 依著 点著 '
                   '著火 著凉 著急 著力 著眼 著实 著手 著装 著陆 著色 著迷 著重 著落 '
                   '著床 著慌 著法 著道 著棋 著衣镜 著生').split():
        mappings[phrase] = phrase.replace('著', '着')
    # Longer matches protect a following noun across word boundaries.
    for phrase in ('本著名', '得著名', '对著名', '对著作', '思想著作'):
        mappings[phrase] = phrase
    # Keep already simplified names intact on subsequent passes, e.g. 乾清宫.
    for target in list(mappings.values()):
        if len(target) > 1 and '乾' in target:
            mappings.setdefault(target, target)
    return mappings


def write_conversion_asset(mappings):
    # The reader uses this small private asset to normalize a selected traditional
    # phrase before it is shown or looked up. It is metadata only and never shown
    # in the dictionary UI.
    lines = sorted(mappings.items(), key=lambda item: (-len(item[0]), item[0]))
    path = ASSETS / 'simplified.map'
    path.write_text(''.join(f'{source}\t{target}\n' for source, target in lines), encoding='utf-8', newline='\n')


def wiktionary(lines, simplify):
    words = defaultdict(entry)
    labels = {'figuratively': '比喻', 'literary': '书面', 'archaic': '古', 'obsolete': '旧',
              'colloquial': '口语', 'dialectal': '方言', 'slang': '俚语', 'derogatory': '贬义'}
    dialects = {'Cantonese', 'Min-Nan', 'Min-Bei', 'Min-Dong', 'Wu', 'Hakka', 'Hokkien',
                'Teochew', 'Jin', 'Gan', 'Xiang', 'Puxian-Min'}
    for line in lines:
        if b'"lang_code": "zh"' not in line:
            continue
        row = json.loads(line)
        word = row['word']
        if row['lang_code'] != 'zh' or not HAN.fullmatch(word) or row['pos'] == 'soft-redirect':
            continue
        readings = []
        for sound in row.get('sounds', []):
            tags = set(sound.get('tags', []))
            if tags not in ({'Mandarin', 'Pinyin'}, {'Mandarin', 'Standard-Chinese', 'Pinyin'}):
                continue
            pronunciation = re.split(r' *[\[(（]', sound.get('zh_pron', ''))[0].strip()
            for pinyin in re.split(r'\s*[，,；;、]\s*', pronunciation):
                if pinyin and not re.search(r'[\u3400-\u9fff0-9¹²³⁴⁵]', pinyin):
                    readings.append(pinyin)
        # 乾 pronounced gān is written 干. Keep its meanings separate from qián.
        key = '干' if word == '乾' and 'gān' in readings else simplify(word)
        glosses = []
        for sense in row.get('senses', []):
            tags = set(sense.get('tags', []))
            if not sense.get('glosses') or tags & (dialects | {'alt-of', 'form-of', 'no-gloss'}):
                continue
            gloss = ' '.join(sense['glosses'][-1].split())
            # Remove extraction markers, retaining the useful subject label.
            gloss = re.sub(r'^\^[‡⁜]\s*', '', gloss)
            # Some senses (e.g. 空) lead with both pinyin and Bopomofo.
            gloss = re.sub(r'^（([^/，]+?)/[\u3105-\u312fˊˇˋ˙]+）', r'（\1）', gloss)
            if not re.search(r'[\u3400-\u9fff\U00020000-\U000323af0-9]', gloss):
                continue
            if re.search(r'__|發音和釋義|仅按字面意思|僅按字面意思|\{\{|\[\[|zh-hans:|zh-hant:|[\u3105-\u312f]', gloss):
                continue
            label = next((f'〔{v}〕' for k, v in labels.items() if k in tags), '')
            text = simplify(gloss).replace('^([来源请求])', '').strip()
            text = text.replace(':Template:数 ', '〔数学〕').removeprefix(':Template:儿 ')
            if ':Template:' in text:
                continue
            text = re.sub(r'([\u3400-\u9fff]{1,16})／\1', r'\1', text)
            if text and text != key:
                glosses.append(label + text)
        if not (readings or glosses):
            continue
        record = words[key]
        record['sources'].append(word)
        record['pinyin'].extend(readings)
        record['glosses'].extend(glosses)
    return words


def entry():
    return {'pinyin': [], 'sources': [], 'glosses': []}


def add_supplement(words, simplify):
    if not SUPPLEMENT.exists():
        raise FileNotFoundError(f'Missing tracked supplement: {SUPPLEMENT}')
    added = 0
    for line_number, line in enumerate(SUPPLEMENT.read_text(encoding='utf-8').splitlines(), 1):
        if not line:
            continue
        fields = line.split('\t')
        if len(fields) not in (2, 3):
            raise ValueError(f'Invalid supplement row {line_number}')
        word, gloss = (simplify(value.strip()) for value in fields[:2])
        if not HAN.fullmatch(word) or not gloss:
            raise ValueError(f'Invalid supplement row {line_number}')
        record = words[word]
        # Original dictionary definitions take precedence. These are only
        # checked, concise modern simplified definitions for missing entries.
        if not record['glosses']:
            record['glosses'].append(gloss)
            record['supplemental'] = True
            added += 1
        if len(fields) == 3 and not record['pinyin']:
            record['pinyin'].append(fields[2].strip())
    print('Supplemental definitions', added)


def add_unihan(words, archive, simplify):
    for name in ['Unihan_Readings.txt', 'Unihan_IRGSources.txt']:
        for line in archive.read(name).decode().splitlines():
            if not line.startswith('U+'):
                continue
            code, field, value = line.split('\t')
            if field not in {'kMandarin', 'kXHC1983', 'kTotalStrokes'}:
                continue
            word = chr(int(code[2:], 16))
            if simplify(word) != word:
                continue
            if word == '乾' and field != 'kTotalStrokes':
                continue  # The two readings were disambiguated above.
            if field == 'kMandarin':
                words[word]['pinyin'] = value.split() + words[word]['pinyin']
            elif field == 'kXHC1983':
                words[word]['pinyin'].extend(s.split(':')[1] for s in value.split())
            elif word in words:
                words[word]['strokes'] = int(value.split()[0])


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    source = parser.parse_args().directory
    for filename, digest in SOURCES.items():
        with (source / filename).open('rb') as stream:
            if hashlib.file_digest(stream, 'sha256').hexdigest() != digest:
                raise ValueError('Unexpected snapshot, review before updating: ' + filename)
    ASSETS.mkdir(parents=True, exist_ok=True)
    with ZipFile(source / 'opencc_python_reimplemented-0.1.7-py2.py3-none-any.whl') as archive:
        mappings = conversion_table(archive)
        simplify = converter(mappings)
        write_conversion_asset(mappings)
    with gzip.open(source / 'zh-extract.jsonl.gz') as lines:
        words = wiktionary(lines, simplify)
    with ZipFile(source / 'Unihan.zip') as archive:
        add_unihan(words, archive, simplify)
    add_supplement(words, simplify)
    for record in words.values():
        for key in ('pinyin', 'sources', 'glosses'):
            record[key] = list(dict.fromkeys(record[key]))
    print('With definitions', sum(bool(r['glosses']) for r in words.values()))
    pack('chinese', words)
