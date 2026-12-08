"""Compare les classeurs écrits par CajScanne (Kotlin) à ceux de build.py (skill factures-caj-compta).

Usage : python3 -I compare.py DOSSIER_TEST CHEMIN_BUILD_PY
"""
import datetime as dt
import glob
import subprocess
import sys
from pathlib import Path

from openpyxl import load_workbook

out = Path(sys.argv[1])
build = sys.argv[2]
fail = 0


def report(ok, msg):
    global fail
    print(('OK   ' if ok else 'FAIL ') + msg)
    if not ok:
        fail += 1


for typ, fodec in (('achats', 'non'), ('ventes', 'oui')):
    py = out / f'py_{typ}'
    py.mkdir(exist_ok=True)
    r = subprocess.run([sys.executable, build, '--type', typ, '--in', str(out / f'{typ}.json'), '--annee', '2026',
                        '--fodec', fodec, '--timbre', '1', '--out', str(py)], capture_output=True, text=True)
    if r.returncode:
        print(r.stdout, r.stderr)
        report(False, f'build.py {typ}')
        continue
    caj_py = load_workbook(glob.glob(str(py / f'CAJ_*_2026_*.xlsx'))[0])
    caj_kt = load_workbook(out / f'kt_caj_{typ}.xlsx')
    ctl_py = load_workbook(glob.glob(str(py / f'Controle_*_2026_*.xlsx'))[0])
    ctl_kt = load_workbook(out / f'kt_ctrl_{typ}.xlsx')

    for name, a, b, skip_rows in (('CAJ', caj_py, caj_kt, set()), ('Contrôle', ctl_py, ctl_kt, set())):
        report(a.sheetnames == b.sheetnames, f'{typ} {name} feuilles {a.sheetnames} / {b.sheetnames}')
        for sn in a.sheetnames:
            wa, wb_ = a[sn], b[sn]
            report((wa.max_row, wa.max_column) == (wb_.max_row, wb_.max_column),
                   f'{typ} {name}/{sn} taille {wa.max_row}x{wa.max_column} / {wb_.max_row}x{wb_.max_column}')
            diffs = []
            for row in range(1, wa.max_row + 1):
                for col in range(1, wa.max_column + 1):
                    ca, cb = wa.cell(row, col), wb_.cell(row, col)
                    va, vb = ca.value, cb.value
                    if sn == 'Paramètres' and wa.cell(row, 1).value in ('Références', 'Généré le') and col == 2:
                        continue
                    if isinstance(va, float) or isinstance(vb, float) or isinstance(va, int) or isinstance(vb, int):
                        same = va is not None and vb is not None and abs(float(va) - float(vb)) < 1e-9
                        same = same or (va is None and vb is None)
                    else:
                        same = va == vb
                    if not same:
                        diffs.append(f'{ca.coordinate} valeur {va!r} / {vb!r}')
                    if va is not None and ca.number_format != cb.number_format:
                        diffs.append(f'{ca.coordinate} format {ca.number_format!r} / {cb.number_format!r}')
                    if va is not None and bool(ca.font.bold) != bool(cb.font.bold):
                        diffs.append(f'{ca.coordinate} gras {ca.font.bold} / {cb.font.bold}')
                    fa_ = ca.fill.fgColor.rgb if ca.fill and ca.fill.fill_type == 'solid' else None
                    fb_ = cb.fill.fgColor.rgb if cb.fill and cb.fill.fill_type == 'solid' else None
                    if va is not None and (fa_ or '')[-6:] != (fb_ or '')[-6:]:
                        diffs.append(f'{ca.coordinate} couleur {fa_} / {fb_}')
            report(not diffs, f'{typ} {name}/{sn} cellules' + ('' if not diffs else ' : ' + ' | '.join(diffs[:8])))
            wa_w = {k: round(v.width) for k, v in wa.column_dimensions.items() if v.width}
            wb_w = {k: round(v.width) for k, v in wb_.column_dimensions.items() if v.width}
            report(wa_w == wb_w, f'{typ} {name}/{sn} largeurs' + ('' if wa_w == wb_w else f' {wa_w} / {wb_w}'))
        if name == 'Contrôle':
            report(a['Contrôle'].freeze_panes == b['Contrôle'].freeze_panes, f'{typ} volets figés {a["Contrôle"].freeze_panes} / {b["Contrôle"].freeze_panes}')

print('ÉCHECS', fail)
sys.exit(1 if fail else 0)
