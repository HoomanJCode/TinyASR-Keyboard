"""Host-only spelling experiment. No microphone, editor access or Android dependencies."""
from collections import defaultdict
import re


# Crude consonant approximations. Capital letters denote the ch and sh digraphs.
ENGLISH = (
    ('ture$', 'C'), ('tion|sion', 'Sn'), ('ph', 'f'), ('th', 't'), ('sh', 'S'),
    ('ch', 'C'), ('c(?=[eiy])', 's'), ('c|q', 'k'), ('g(?=[eiy])', 'j'),
    ('x', 'ks'), ('z', 's'), ('[aeiouyw]', ''),
)
PERSIAN = {
    'ا': '', 'آ': '', 'ی': '', 'و': '', 'ب': 'b', 'پ': 'p', 'ت': 't', 'ث': 's',
    'ج': 'j', 'چ': 'C', 'ح': 'h', 'خ': 'x', 'د': 'd', 'ذ': 's', 'ر': 'r', 'ز': 's',
    'ژ': 'j', 'س': 's', 'ش': 'S', 'ص': 's', 'ض': 's', 'ط': 't', 'ظ': 's', 'ع': '',
    'غ': 'q', 'ف': 'f', 'ق': 'q', 'ک': 'k', 'گ': 'g', 'ل': 'l', 'م': 'm', 'ن': 'n', 'ه': 'h',
}


def collapse(text):
    return re.sub(r'(.)\1+', r'\1', text)


def make_filter(context, clean):
    terms = defaultdict(set)
    for line in context:
        for word in re.findall('[a-z]{4,}', line.lower()):
            key = word
            for pattern, replacement in ENGLISH:
                key = re.sub(pattern, replacement, key)
            key = collapse(key)
            if len(key) >= 4:
                terms[key].add(word)
    lookup = {k: next(iter(v)) for k, v in terms.items() if len(v) == 1}
    print('Context rows', len(context), 'unique keys', len(lookup))

    def propose(word):
        if word.get('join'):
            return None
        text = clean(word['text'])
        key = collapse(''.join(PERSIAN.get(c, '?') for c in text))
        return lookup.get(key)

    return propose
