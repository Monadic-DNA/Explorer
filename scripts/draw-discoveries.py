"""Draw the collection medallions and owl poses from the original sleeping owl SVG."""
from pathlib import Path
import math
ink='#28193d'
cream='#fffaed'
lilac='#b9a9ec'
gold='#f6cc90'
sage='#a5d1b8'
rose='#f6b8ad'
blue='#a3cce5'
def path(d,f='none',c=ink,w=2):
 return f'<path d="{d}" fill="{f}" stroke="{c}" stroke-width="{w}"/>'
def circle(x,y,r,f,c=ink,w=2):
 return f'<circle cx="{x}" cy="{y}" r="{r}" fill="{f}" stroke="{c}" stroke-width="{w}"/>'
def star(x,y,r,f=gold):
 return f'<g transform="translate({x} {y}) scale({r/10})">'+path('M0 -11Q1 -1 10 0Q1 1 0 11Q-1 1 -10 0Q-1 -1 0 -11Z',f,'none')+'</g>'
def group(angle,s):
 return f'<g transform="rotate({angle} 70 70)">'+s+'</g>'
def icon(name,s,bg):
 ring=circle(70,70,61,bg,ink,1.8)+circle(70,70,53,'none',ink,0.8)
 ring+=''.join(group(i*10,path('M70 10v'+('6' if i%3==0 else '3'),'none',ink,1.2)) for i in range(36))
 svg='<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 140 140" stroke-linecap="round" stroke-linejoin="round">\n'+ring+s+star(118,22,10)+star(129,40,4,cream)+star(16,107,7)+star(25,118,3,cream)+'</svg>'
 Path('design/vault/art/dial-'+name+'.svg').write_text(svg.replace('><','>\n<')+'\n')
icon('chat',path('M52 54Q52 42 66 42H93Q108 42 108 57V72Q108 85 98 86L101 101L83 86H63Q52 86 52 75Z',lilac)+path('M32 55Q32 38 49 38H74Q90 38 90 55V66Q90 82 74 82H58L39 96L42 81Q32 79 32 66Z',cream)+star(61,59,16,ink)+star(76,50,6,'#be7045'),rose)
icon('reports',path('M30 49Q47 43 70 56Q94 43 110 49V100Q89 94 70 105Q50 94 30 100Z',lilac)+path('M35 42Q52 41 70 51Q88 41 105 42V94Q87 92 70 101Q52 92 35 94Z',cream)+path('M70 51V100M43 54L60 58M43 64L60 68M43 74L56 77M80 84L97 80')+star(88,64,13,ink)+star(67,33,11,'#a45246'),gold)
icon('you',path('M70 107Q59 57 36 49Q29 92 70 107Z',sage)+path('M70 107Q76 58 106 54Q111 95 70 107Z',sage)+path('M70 106L46 66M70 106L94 69M70 106V57')+''.join(group(i*60,path('M70 70C42 51 62 22 77 36Q88 47 70 70Z',rose)) for i in range(6))+circle(70,70,12,gold)+star(70,70,8,ink),cream)
icon('more',circle(70,70,36,cream)+''.join(group(90*i,path('M70 26L78 70L70 114L62 70Z',lilac)) for i in range(2))+group(32,path('M70 25L80 70L70 115L60 70Z',rose)+path('M70 25V115L60 70Z',ink))+circle(70,70,6,gold),blue)
icon('vault',path('M47 62V50A23 23 0 0 1 93 50V62H82V50A12 12 0 0 0 58 50V62Z',cream)+path('M46 56H94Q103 56 103 65V95Q103 104 94 104H46Q37 104 37 95V65Q37 56 46 56Z',gold)+circle(70,79,17,cream)+path('M67 81A6 6 0 1 1 73 81L76 90H64Z',ink),sage)
icon('settings',''.join(path(f'M34 {y}H106')+circle(x,y,9,f) for x,y,f in [(55,46,rose),(88,70,sage),(63,94,gold)]),cream)
icon('premium',path('M30 58L50 36H90L110 58L70 104Z',cream)+path('M30 58H110L70 104Z',lilac)+path('M51 58L70 36L89 58L70 104Z',rose)+path('M51 58H89L70 104Z',gold)+star(100,36,12,ink),cream)
icon('browse',group(-33,path('M64 68L36 99M64 68L76 110M64 68L94 91')+path('M28 46H101V72H28Z',cream)+path('M55 43H102V75H55Z',gold)+path('M97 39H108V80H97ZM24 43H33V75H24Z',lilac)+circle(64,73,7,rose))+star(47,39,11,ink)+star(30,56,5,ink),blue)
icon('matches',''.join(path(f'M{70-22*math.cos(i*.44):.2f} {34+6*i}H{70+22*math.cos(i*.44):.2f}','none','#8e728c',1.4) for i in range(13))+''.join(path('M48 32C48 62 92 75 92 108M92 32C92 62 48 75 48 108','none',c,w) for c,w in [(ink,9),(lilac,5)])+star(97,65,10,ink),cream)
icon('health',path('M70 105C-7 50 48 19 70 52C92 19 147 50 70 105Z',rose)+path('M35 70H55L62 58L71 82L79 64L84 70H105'),cream)
icon('time',path('M44 34H96Q96 58 75 70Q96 82 96 106H44Q44 82 65 70Q44 58 44 34Z',cream)+path('M52 48H88L70 67Z M49 102Q70 74 91 102Z',gold)+path('M40 34H100M40 106H100M70 68V86'),blue)
icon('traits',''.join(group(i*45,path('M70 34V23')) for i in range(8))+path('M70 34Q73 67 106 70Q73 73 70 106Q67 73 34 70Q67 67 70 34Z',gold)+star(70,70,16,ink),lilac)
icon('overview',circle(70,70,32,gold)+group(-25,path('M40 61C-2 61 14 87 70 87C126 87 142 61 100 61', 'none',ink,9)+path('M40 61C-2 61 14 87 70 87C126 87 142 61 100 61','none',lilac,5))+star(43,35,10,ink),cream)
icon('fitness',path('M29 83Q44 74 55 42L76 48Q74 63 87 69L108 78V94H30Z',lilac)+path('M30 86H108V96H30Z',cream)+path('M67 57L78 53M71 65L82 61M78 72L88 68M38 80Q52 71 57 84')+star(95,43,12,ink),sage)
icon('skin',path('M70 30C59 50 41 65 41 80A29 29 0 0 0 99 80C99 65 81 50 70 30Z',blue)+path('M53 77Q50 88 62 96','none',cream,5)+star(92,53,14,ink)+star(106,39,6,ink),rose)
icon('mood', ''.join(group(i*30,path('M70 28V37')) for i in range(12))+circle(70,70,26,gold)+path('M54 68q5 -8 10 0M76 68q5 -8 10 0M64 78q6 7 12 0')+circle(57,76,3,rose,'none')+circle(83,76,3,rose,'none'),cream)
icon('aging',path('M68 105Q80 86 65 56M68 85Q31 84 35 52Q68 52 68 85M70 75Q71 41 103 39Q107 75 70 75Z',sage)+path('M49 65L68 85M70 75L92 52M47 106Q68 98 90 106')+star(54,42,12,ink),gold)
icon('favorites',path('M70 107C-11 49 47 17 70 51C93 17 151 49 70 107Z',rose)+star(71,69,15,cream)+star(101,43,11,ink),cream)
icon('journal',path('M40 34H91Q101 34 101 44V105H40Z',cream)+path('M40 34H93Q101 34 101 44V96H40Z',lilac)+path('M52 34V96M34 48H45M34 64H45M34 80H45')+path('M76 96V111L83 105L90 111V96',rose)+star(76,64,16,ink),blue)

art = Path('design/vault/art')
owl = (art/'home-owl.svg').read_text()
eyes = 'M63 102q9 11 19 0M104 102q9 11 19 0'
moon = owl[owl.index('<circle cx="18"'):owl.index('<g color="#ffda98"')]
for pose, offset in [('morning',0),('afternoon',4),('blink',None)]:
    sun = circle(18,-20,40,gold,'none') + ''.join(
        f'<path transform="rotate({angle} 18 -20)" stroke="{gold}" d="M18 -64v-5"/>'
        for angle in range(0,360,20))
    frame = owl.replace(moon,sun)
    if offset is not None:
        pupils = ''.join(circle(x,103,10,cream)+circle(x+offset,103,6,ink)+circle(x+offset-2,101,2,cream,'none')
                         for x in (73,114))
        frame = frame.replace(eyes,'').replace('<path d="M88 111',pupils+'<path d="M88 111')
    (art/f'home-owl-{pose}.svg').write_text(frame)

# Separate foreground layers use the same coordinates as the owl, including its blink frame.
wings = path('M51 132Q46 160 69 158Q75 146 51 132Z M134 132Q143 160 119 158Q111 146 134 132Z',lilac)
book = path('M57 129Q76 125 93 136Q111 125 129 129V170Q111 166 93 177Q76 166 57 170Z',cream)
book += path('M93 136V177 M71 139L84 142 M71 148L84 151 M71 157L84 160') + star(110,150,10,ink)
heart = path('M93 179C17 140 73 109 93 136C115 107 168 140 93 179Z',rose) + star(107,142,7,cream)
letter = path('M51 126H136V177H51Z',cream)+path('M51 177L93 143L136 177Z',gold)
letter += path('M51 126L93 159L136 126Z',cream)+circle(93,154,8,rose)+star(93,154,5,ink)
for name, item in [('journal',book),('favorites',heart),('letter',letter)]:
    layer = owl.splitlines()[0] + '\n<g transform="translate(33 53) scale(.60)">' + item + wings + '</g>\n</svg>\n'
    (art/f'home-owl-{name}.svg').write_text(layer)

# The owl peeks over the ivory panel on a share card.
face = (art/'home-owl-morning.svg').read_text().split('<g stroke-width="2.1">')[1].split('</g>')[0]
peek = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 360 154" stroke="#28193d" fill="none" stroke-width="2" stroke-linejoin="round" stroke-linecap="round">'
peek += circle(200,112,90,gold,'none') + circle(200,112,98,'none',gold,1)
peek += '<g transform="translate(78 -15) scale(1.08)">' + face + '</g>'
peek += ''.join(star(x,y,r,c) for x,y,r,c in [(66,60,13,gold),(94,33,6,cream),(310,79,11,cream),(323,58,5,gold),(42,94,6,cream)])
peek += path('M0 119Q180 101 360 119V154H0Z','#fffaf3','none')
peek += path('M131 108Q142 95 159 112Q156 139 125 138Z M236 108Q226 95 208 112Q211 139 242 138Z',lilac)
(art/'home-owl-peek.svg').write_text(peek+'</svg>\n')

icon('coffee',circle(93,70,16,cream)+circle(93,70,10,gold)
     +path('M36 54H94V71Q94 98 65 98Q36 98 36 71Z',cream)
     +path('M30 98H102Q96 106 84 106H47Q35 106 30 98Z',rose)
     +path('M52 47C40 39 65 36 51 28M70 47C57 40 82 37 70 26')
     +star(65,74,14,ink),gold)

# Accessories use the owl's local coordinates. Leave its wings clear for the book and letter.
scarf = path('M115 129L136 124L155 161L133 171Z',rose)
scarf += path('M132 171l3 7m4-10 3 7m4-10 3 7m3-10 4 6M131 160l18-9')
scarf += path('M51 119Q95 141 139 118L143 133Q98 157 47 134Z',rose)
scarf += path('M58 123l-2 13m20-7-1 12m19-10v12m20-14 1 12m16-19 4 13','none',cream,4)
def flower(x,y,r):
    petals=''.join(circle(x+r*math.cos(i*math.pi/3),y+r*math.sin(i*math.pi/3),r*.72,rose) for i in range(6))
    return petals+circle(x,y,r*.72,gold)
flowers=path('M60 76Q20 80 23 53Q47 52 60 76M58 72Q44 38 79 44Q78 63 58 72',sage)
flowers+=flower(55,71,11)+flower(78,67,6)
glasses=path('M48 99L28 86M138 99L154 86M89 100Q93 95 97 100','none',ink,5)
for x in [72,114]:
    glasses+=circle(x,103,19,gold)+circle(x,103,15,ink)+path(f'M{x-9} 104l10 -10m-6 17 13-13','none',cream,3)
def leaf(x,y,a):
    return f'<g transform="translate({x} {y}) rotate({a})">'+path('M0 0Q-31 -12 -8 -39Q12 -22 0 0Z','#eb9861')+path('M3 7L-8 -29M-4 -14L-12 -19M-4 -10L2 -18')+'</g>'
leaves=leaf(39,135,-48)+leaf(156,53,56)+leaf(201,149,35)
pencil=group(-37,path('M62 27H78V94L70 113L62 94Z',gold)+path('M62 27Q70 17 78 27V42H62Z',rose)+path('M62 94H78L70 113Z',cream)+path('M67 106H73L70 113Z',ink)+path('M70 45V92'))
icon('notes',pencil+star(95,48,12,ink),sage)
for key,shape in [('winter',scarf),('spring',flowers),('summer',glasses),('autumn',leaves),('pencil',f'<g transform="translate(34 100) scale(.76)">{pencil}</g>'+wings)]:
    layer=owl.splitlines()[0]+'\n<g transform="translate(33 53) scale(.60)">'+shape+'</g>\n</svg>\n'
    (art/f'home-owl-{key}.svg').write_text(layer)
