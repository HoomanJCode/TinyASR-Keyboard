"""Offline evaluation of WordProbe output. Scored references never enter a candidate filter."""
import argparse
import hashlib
import json
import pathlib
import re
import unicodedata
from collections import Counter

ROOT = pathlib.Path(__file__).resolve().parents[1]
AUDIO = ROOT / '.deps/smoke'
DEV = [0, 2, 3, 4, 5, 8, 9, 14]
HELD = [15, 16, 18, 20, 26, 27, 30, 33, 34, 36, 37, 42]


def clean(text):
    s = unicodedata.normalize('NFKC', text).lower().replace('ي', 'ی').replace('ك', 'ک')
    return ''.join(c for c in s if c.isalnum())


def aligned(ref, words):
    # Freeze a minimum word-edit alignment BEFORE any replacement. A repeated
    # correct string elsewhere in the utterance cannot earn credit here.
    grid = [[(i, None) for i in range(len(words)+1)]]
    for i, token in enumerate(ref):
        row = [(i+1, None)]
        for j, word in enumerate(words):
            row.append(min((grid[i][j][0]+(token != word), 0),
                           (grid[i][j+1][0]+1, 1), (row[j][0]+1, 2)))
        grid.append(row)
    i, j = len(ref), len(words)
    locations = {}
    while i and j:
        direction = grid[i][j][1]
        if direction == 0:
            locations[j-1] = i-1
        i -= direction != 2
        j -= direction != 1
    return locations, grid[-1][-1][0]


def proposed(word):
    def candidate(window):
        hits = []
        for en in word.get(window, []):
            overlap = min(word['end'], en['end']) - max(word['start'], en['start'])
            if overlap >= max(.12, .25*(word['end']-word['start']), .60*(en['end']-en['start'])):
                hits.append(clean(en['text']))
        if len(hits) == 1 and re.fullmatch('[a-z]{4,}', hits[0]):
            return hits[0]
    a, b = candidate('pad280'), candidate('pad620')
    if a and a == b:
        return a


def score(group, cases, refs, propose=proposed):
    counts = Counter()
    for name in cases:
        ref = [clean(w) for w in refs[name].split() if clean(w)]
        words = cases[name]
        base = [clean(w['text']) for w in words]
        out = base.copy()
        positions, edits = aligned(ref, base)
        counts['baseline_edits'] += edits
        counts['reference_words'] += len(ref)
        counts['targets'] += sum(bool(re.fullmatch('[a-z]+', t)) for t in ref)
        for j, word in enumerate(words):
            guess = propose(word)
            if not guess or (j+1 < len(words) and words[j+1].get('join')):
                continue
            out[j] = guess
            i = positions.get(j)
            expected = ref[i] if i is not None else '<insertion>'
            counts['accepted'] += 1
            counts['exact'] += guess == expected
            counts['false_latin'] += guess != expected
            counts['lost_correct_persian'] += base[j] == expected and not expected.isascii()
            print(name, j, base[max(0,j-1):j+2], '=>', guess, 'expected', expected)
        counts['candidate_edits'] += aligned(ref, out)[1]
        counts['baseline_latin'] += sum(bool(re.search('[a-z]', t)) for t in base)
    print(group, len(cases), dict(counts))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('probe', type=pathlib.Path)
    parser.add_argument('--lexicon', action='store_true', help='use the disjoint Persian-English lexicon experiment')
    args = parser.parse_args()
    for line in (ROOT/'tests/word-fixtures.sha256').read_text().splitlines():
        digest, name = line.split()
        if name in ('metadata.jsonl', 'fa.tsv') and hashlib.sha256((AUDIO/name).read_bytes()).hexdigest() != digest:
            raise ValueError('Unexpected label file: '+name)
    rows = list(map(json.loads, (AUDIO/'metadata.jsonl').read_text().splitlines()))
    propose = proposed
    if args.lexicon:
        from word_lexicon import make_filter
        source = rows[100:]
        for key in ('file_name', 'audio_file', 'transcript'):
            if {r[key] for r in source} & {rows[i][key] for i in DEV+HELD}:
                raise ValueError('Lexicon overlaps evaluation: '+key)
        propose = make_filter([r['transcript'] for r in source], clean)
        print('Probe SHA-256', hashlib.sha256(args.probe.read_bytes()).hexdigest())
    refs = {str(i): rows[i]['transcript'] for i in DEV+HELD}
    for line in (AUDIO/'fa.tsv').read_text().splitlines():
        _, name, ref, *_ = line.split('\t')
        refs[pathlib.Path(name).stem] = ref
    cases = {pathlib.Path(r['file']).stem: r['words'] for r in map(json.loads, args.probe.read_text().splitlines())}
    controls = {k:v for k,v in cases.items() if len(k)>10}
    if len(cases) != 34 or len(controls) != 14 or any(re.search('[a-zA-Z]', refs[k]) for k in controls):
        raise ValueError('Expected 20 code-switch and 14 Persian-only clips')
    for label, group in [('development', DEV), ('held out', HELD)]:
        score(label, {str(i):cases[str(i)] for i in group}, refs, propose)
    score('Persian only', controls, refs, propose)
