"""Generate VibeIcons.kt (Compose ImageVectors) from the mockups' inline Lucide-style SVG icons."""
import json, re, sys, pathlib

icons = json.load(open(sys.argv[1], encoding='utf-8'))
out = pathlib.Path(sys.argv[2])
names = {
 'I1':'ArrowLeft','I2':'MoreVertical','I3':'Plus','I4':'Pen','I5':'Trash','I6':'Video','I7':'MapPin','I8':'Bell',
 'I9':'Calendar','I10':'Close','I11':'Clock','I12':'Globe','I13':'Refresh','I14':'Users','I15':'Eye','I16':'File',
 'I17':'Archive','I18':'MessageText','I19':'Search','I20':'Vibrate','I21':'Moon','I22':'Sun','I23':'Music',
 'I24':'Hourglass','I25':'AlarmClock','I26':'Play','I27':'Pause','I28':'Backspace','I29':'Phone','I30':'Message',
 'I31':'Grid','I32':'Image','I33':'Download','I34':'CloudSun','I35':'PhoneMissed','I36':'Flashlight','I37':'Camera',
 'I38':'Mail','I39':'User','I40':'Tv','I41':'Headphones','I42':'Calculator','I43':'Sliders','I44':'Folder',
 'I45':'Battery','I46':'Wifi','I47':'Shift','I48':'Enter','I49':'Send','I50':'Star','I51':'LockOpen',
 'I52':'ArrowUp','I53':'Smile','I54':'Mic','I55':'Shield','I56':'Ban','I57':'Info','I58':'Tag','I59':'Palette',
 'I60':'Link','I61':'Volume','I62':'Gear','I63':'ChevronLeft','I64':'Share','I65':'SkipBack','I66':'SkipForward',
 'I67':'RotateCw','I68':'Check','I69':'Bluetooth','I70':'Watch','I71':'Car','I72':'BatteryHalf','I73':'Plane',
 'I74':'Hotspot','I75':'Target','I76':'Cast','I77':'CloseBold','I78':'PlusBold','I79':'Power','I80':'SimCard',
 'I81':'Siren','I82':'Lock','I83':None,'I84':'UserPlus','I85':'PhoneOutgoing','I86':'PhoneIncoming','I87':'Copy',
 'I88':'StarFilled','I89':'Dialpad','I90':'MicOff','I91':None,'I92':'PhoneOff','I93':'Voicemail',
 'I94':'Accessibility','I95':'Building','I96':'RotateCcw','I97':'Type','I98':'Pointer','I99':'Key','I100':'Nfc',
 'I101':'Printer','I102':'HardDrive','I103':'Languages','I104':'ArrowRight','I105':'Bed',
 'I106':'Zap',
}
# Icons that are the same drawing as another one (same paths, other order or other fill colour).
aliases = {'I83': 'PhoneMissed', 'I91': 'Dialpad'}

def num(v): return float(v)
def f(x):
    s = ('%.4f' % x).rstrip('0').rstrip('.')
    return s if s not in ('-0', '') else '0'

def circle(a):
    cx, cy, r = num(a['cx']), num(a['cy']), num(a['r'])
    return 'M%s %sa%s %s 0 1 0 %s 0a%s %s 0 1 0 %s 0Z' % (f(cx - r), f(cy), f(r), f(r), f(2 * r), f(r), f(r), f(-2 * r))

def rect(a):
    x, y, w, h = num(a['x']), num(a['y']), num(a['width']), num(a['height'])
    rx = num(a.get('rx', a.get('ry', '0'))); ry = num(a.get('ry', a.get('rx', '0')))
    if rx == 0:
        return 'M%s %sh%sv%sh%sZ' % (f(x), f(y), f(w), f(h), f(-w))
    return ('M%s %sh%sa%s %s 0 0 1 %s %sv%sa%s %s 0 0 1 %s %sh%sa%s %s 0 0 1 %s %sv%sa%s %s 0 0 1 %s %sZ' % (
        f(x + rx), f(y), f(w - 2 * rx), f(rx), f(ry), f(rx), f(ry), f(h - 2 * ry), f(rx), f(ry), f(-rx), f(ry),
        f(-(w - 2 * rx)), f(rx), f(ry), f(-rx), f(-ry), f(-(h - 2 * ry)), f(rx), f(ry), f(rx), f(-ry)))

lines = []
for ic in icons:
    name = names[ic['id']]
    if name is None: continue
    head_fill = ic['fill'] not in (None, 'none')
    sw = ic['stroke_width'] or '1.5'
    calls = []
    for m in re.finditer(r'<(path|circle|rect)\s([^>]*?)/?>', ic['body']):
        tag, attrs = m.group(1), dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(2)))
        d = attrs['d'] if tag == 'path' else circle(attrs) if tag == 'circle' else rect(attrs)
        fill = attrs.get('fill'); stroke = attrs.get('stroke')
        filled = head_fill if fill is None else fill != 'none'
        stroked = stroke != 'none'
        kind = 'both' if filled and stroked else 'fill' if filled else 'stroke'
        calls.append('            %s("%s")' % (kind, d))
    lines.append('    /** Mockup icon %s. */\n    val %s: ImageVector by lazy {\n        lucideIcon("%s", strokeWidth = %sf) {\n%s\n        }\n    }\n' % (
        ic['id'], name, name, sw, '\n'.join(calls)))

out.write_text('''package com.vibeos.ui.icons

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// GENERATED from design/mockups/*.dc.html by tools/condense.py + tools/genicons.py. Do not edit by hand.
// Every icon is a 24x24 line drawing (round caps and joins). Paths are drawn in one colour;
// the colour comes from the tint at the call site (see VibeIcon).

/** Builder scope for one icon: add stroked, filled, or stroked-and-filled paths. */
class LucideIconScope internal constructor(
    private val builder: ImageVector.Builder,
    private val strokeWidth: Float,
) {
    private val ink = SolidColor(Color.Black)

    fun stroke(pathData: String) = add(pathData, filled = false, stroked = true)
    fun fill(pathData: String) = add(pathData, filled = true, stroked = false)
    fun both(pathData: String) = add(pathData, filled = true, stroked = true)

    private fun add(pathData: String, filled: Boolean, stroked: Boolean) {
        builder.addPath(
            pathData = addPathNodes(pathData),
            fill = if (filled) ink else null,
            stroke = if (stroked) ink else null,
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}

internal fun lucideIcon(name: String, strokeWidth: Float, content: LucideIconScope.() -> Unit): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    LucideIconScope(builder, strokeWidth).content()
    return builder.build()
}

object VibeIcons {
''' + '\n'.join(lines) + '}\n', encoding='utf-8')
print('wrote', sum(1 for v in names.values() if v), 'icons')
