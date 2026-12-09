"""Rebuild the bundled tables from the supplied PDF (requires pypdf).

Run from the repository root: python scripts/extract_scores.py
Blank cells stay blank: the app awards the highest earned threshold, never interpolates.
"""
from pathlib import Path
import csv
import hashlib
import re
from pypdf import PdfReader

source = Path('AFT_Scoring_Scales_250601.pdf')
reader = PdfReader(source)
events = {0: 'MDL', 1: 'HRP', 2: 'SDC', 3: 'SDC', 4: 'PLK', 5: 'PLK', 6: 'RUN', 7: 'RUN'}
rows = {}
for page_index, event in events.items():
    for line in reader.pages[page_index].extract_text().splitlines():
        cells = line.split()
        # The PDF stores failing HRP cells as one contiguous run of digits.
        if event == 'HRP' and len(cells) == 3 and re.fullmatch(r'(\d)\1{19}', cells[1]):
            cells = [cells[0], *list(cells[1]), cells[2]]
        if len(cells) != 22 or not cells[0].isdigit() or cells[-1] != cells[0]:
            continue
        points = int(cells[0])
        assert 0 <= points <= 100
        values = []
        for cell in cells[1:-1]:
            if cell == '---':
                values.append('')
            elif ':' in cell:
                minutes, seconds = map(int, cell.split(':'))
                assert 0 <= seconds < 60
                values.append(minutes * 60 + seconds)
            else:
                values.append(int(cell))
        key = (event, points)
        assert key not in rows or rows[key] == values, key
        rows[key] = values

for event in set(events.values()):
    expected = set(range(61, 101)) | set(range(0, 61, 10)) if event in ('MDL', 'HRP') else set(range(101))
    assert {p for e, p in rows if e == event} == expected, event
    for column in range(20):
        thresholds = [rows[(event, p)][column] for p in sorted(expected) if rows[(event, p)][column] != '']
        assert thresholds == sorted(thresholds, reverse=event in ('SDC', 'RUN')), (event, column)

output = Path('app/src/main/assets/aft_scores.csv')
with output.open('w', newline='') as f:
    writer = csv.writer(f)
    writer.writerow(['event', 'points', *[f'{age}_{sex}' for age in ('17-21','22-26','27-31','32-36','37-41','42-46','47-51','52-56','57-61','62+') for sex in ('MC','F')]])
    for (event, points), values in sorted(rows.items()):
        writer.writerow([event, points, *values])
print(f'Wrote {len(rows)} verified rows; PDF SHA-256: {hashlib.sha256(source.read_bytes()).hexdigest()}')
