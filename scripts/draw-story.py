"""Draw the mobile or web discovery story plates. Run after draw-discoveries.py."""
import argparse
import runpy
from pathlib import Path
from math import sin,cos,pi

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--web', action='store_true', help='Draw web scenes with the nucleotide mascot.')
web=parser.parse_args().web
root=Path(__file__).resolve().parents[1]
art=root/'design/vault/art'
output=root/'public/vault' if web else art
mascot=runpy.run_path(str(root/'scripts/draw-nucleotide.py'))
if web:
    (output/'nucleotide.svg').write_text(mascot['render'](), encoding='utf-8')
ink='#28193d'
milk='#fff6df'
gold='#ffc67c'
rose='#f69894'
leaf='#8fcab2'
blue='#92c8e2'
lilac='#b8a5ea'
coral='#da7257'
def p(d,f='none',c=ink,w=2):
    return f'<path d="{d}" fill="{f}" stroke="{c}" stroke-width="{w}"/>'
def oval(x,y,a,b,f,c=ink,w=2):
    return f'<ellipse cx="{x}" cy="{y}" rx="{a}" ry="{b}" fill="{f}" stroke="{c}" stroke-width="{w}"/>'
def dot(x,y,r,f,c=ink,w=2):
    return oval(x,y,r,r,f,c,w)
def g(t,s):
    return f'<g transform="{t}">{s}</g>'
def at(x,y,s,k=1,a=0):
    return g(f'translate({x} {y}) rotate({a}) scale({k})',s)
def star(x,y,k=1,f=gold):
    return at(x,y,p('M0 -13Q1 -1 11 0Q1 1 0 13Q-1 1 -11 0Q-1 -1 0 -13Z',f,'none'),k)
def character(x=104,y=1,k=1,pose='morning',prop=''):
    body=mascot['nucleotide'](blink=pose=='blink', waving=not prop)
    return at(x,y,at(-26,-12,body,.48)+prop,k)
def sprig(x,y,angle,k=1,tint=leaf):
    branch=p('M0 0Q-3 -42 0 -70')
    for i in range(4):
        branch+=g(f'translate(0 {-6-14*i}) scale({(-1)**i} 1)',p('M0 0Q-27 -3 -24 -24Q-5 -25 0 0Z',tint)+p('M0 0L-16 -16','none',ink,1))
    return at(x,y,branch+p('M0 -68Q-19 -82 0 -99Q19 -82 0 -68Z',gold),k,angle)
def plate(name,bg,back,front):
    sky=p('M26 172Q9 98 72 66Q116 54 145 29Q210 -16 283 46Q390 52 376 163Q367 229 209 230Q49 233 26 172Z',bg,'none')
    orbit=oval(200,126,163,101,'none',gold,1)
    sparks=''.join(star(x,y,z,ink if bg!=ink and i%2 else gold) for i,(x,y,z) in enumerate([(29,91,1.1),(75,49,.55),(320,30,.8),(374,102,.58),(91,208,.7),(341,199,1.05),(129,19,.5)]))
    base=oval(200,200,151,19,'#674c7c','none')
    body=sky+orbit+'<g opacity=".18">'+base+'</g>'+back+front+sparks
    svg='<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 240" stroke="#28193d" stroke-width="2" fill="none" stroke-linejoin="round" stroke-linecap="round">'
    (output/f'story-{name}.svg').write_text(svg+body.replace('><','>\n<')+'</svg>\n')
def book():
    return p('M35 132Q64 123 94 142Q123 123 154 132V188Q121 182 94 196Q65 182 35 188Z',gold)+p('M40 124Q67 120 94 135Q120 120 149 124V181Q121 176 94 191Q64 176 40 181Z',milk)+p('M94 135V191M52 143l29 5M52 153l29 5M52 163l21 4')+star(122,153,1.2,coral)
def helix(x,y,k):
    return at(x,y,''.join(p(f'M{-14*cos(i*.45):.1f} {-6*i}H{14*cos(i*.45):.1f}','none',coral,1.5) for i in range(16))+p('M-14 0C-14 -30 14 -20 14 -43S-14 -63 -14 -90M14 0C14 -30 -14 -20 -14 -43S14 -63 14 -90','none',ink,2.5),k)
cup=oval(193,202,117,12,milk)+oval(278,158,33,27,gold)+oval(278,158,21,16,'#ffe0c1')+p('M98 122H283Q278 203 212 203H168Q100 193 98 122Z',milk)+p('M100 134H281M106 151H274','none',coral,4)
cup+=''.join(star(x,143,.45,ink) for x in range(120,270,23))+star(190,175,1.4,coral)
plate('coffee','#ffe0c1',sprig(99,185,-28,.85)+helix(292,123,.98)+character(93,-4,1,'afternoon'),cup)
stars=''.join(star(x,y,k,milk) for x,y,k in [(86,82,.65),(135,54,.6),(178,32,.47),(245,43,.37),(306,120,.55),(333,149,.7)])
plate('moon',ink,dot(278,89,54,gold,'none')+dot(255,68,50,ink,'none')+p('M86 82L135 54L178 32L245 43','none',lilac,1)+stars+sprig(302,205,26,.7),character(78,3,1.04,'morning',book()))
fruit=dot(0,0,54,gold)+dot(0,0,46,rose,milk,5)+''.join(g(f'rotate({i*45})',p('M0 0V-45','none',milk,3)+oval(8,-26,2,4,milk,'none')) for i in range(8))
plate('taste','#f7ddbe',sprig(302,171,16,1)+character(54,3,1,'afternoon'),at(262,154,fruit)+p('M167 177L206 138','none',ink,12)+p('M167 177L206 138','none',gold,7)+dot(219,122,34,'none',ink,8)+dot(219,122,34,'none',gold,4)+p('M201 119Q203 106 215 104','none',milk,4))
mirror=p('M277 146L263 191Q260 199 242 199V205H316V199L294 191L284 146Z',gold)+oval(282,105,54,65,gold)+oval(282,105,45,56,blue)+p('M249 109L291 64M260 118L299 78','none',milk,4)+star(300,132,1.2,milk)
plate('mirror','#f7dce2',sprig(84,206,-20,1)+mirror,character(77,1,1,'afternoon',''.join(dot(x,y,1.6,coral,'none') for x,y in [(61,114),(67,118),(71,113),(113,116),(119,119),(125,113)])))
headphones=p('M43 99C28 9 157 9 145 102','none',ink,13)+p('M43 99C28 9 157 9 145 102','none',rose,7)+''.join(oval(x,106,13,22,gold)+oval(x,106,7,15,rose) for x in (43,144))
note=oval(0,0,10,7,ink)+p('M9 0V-43L26 -30V-24L9 -32Z',ink)
plate('music','#ddd7fa',''.join(p(f'M48 {107+i*9}Q121 {54+i*9} 188 {105+i*9}T352 {89+i*9}','none','#9881c4',1.4) for i in range(5))+at(85,106,note,.86,-17)+at(309,96,note,1,12)+at(277,172,note,.7,-15),character(105,11,.98,'blink',headphones))
def shelf(x,y):
    return at(x,y,''.join(at(20*j,0,p(f'M0 0V{-h}H17V0Z',c)+p('M1 -8H16M1 -16H16')) for j,(h,c) in enumerate([(48,rose),(69,milk),(57,leaf),(62,lilac)]))+p('M-10 0H89V9H-10Z',gold))
plate('library','#f8d9bc',shelf(63,116)+shelf(259,116)+shelf(63,189)+shelf(259,189),character(99,5,1,'morning',book()))
mountains=p('M22 178L96 76L137 146L277 45L378 180Z',blue)+p('M70 112L96 76L121 119L97 105L89 116Z M228 80L277 45L311 91L278 76L257 96Z',milk)
flag = 'M247 169V28L303 46L247 65'
plate('mountain','#d4ecf2',mountains+p('M81 202L166 143H219L339 204Z',leaf)+p(flag,rose),character(115,5,.8,'morning',p('M42 71Q94 52 145 71V85Q94 67 42 85Z',rose)+star(94,70,.64,milk)))
tree=p('M272 198L278 100L251 74L283 87L312 51L296 112L293 198Z',coral)
for i in range(15):
    x,y=283+55*cos(i*2*pi/15),90+47*sin(i*2*pi/15)
    tree+=at(round(x),round(y),oval(0,0,14,25,[gold,rose,leaf][i%3]),1,24*i+90)
plate('tree','#e1edda',tree+dot(283,89,34,leaf)+star(283,89,1.7,milk)+sprig(89,200,-26,.9),character(80,22,.91,'afternoon')+p('M210 164L223 193L250 179L245 151L264 129L257 124L236 147Z',blue))
heart=p('M94 190C-12 128 70 100 94 137C123 96 196 132 94 190Z',rose)+p('M55 150H78L85 139L96 164L108 144L115 150H134', 'none',ink,2.8)
plate('heart','#f9d8e1',sprig(119,207,-26,1.2)+sprig(285,204,29,1.1)+dot(203,108,82,gold,'none'),character(108,4,1,'morning',heart))
scale=p('M82 37H121V202H82Z',gold)+''.join(p(f'M82 {y}h{21 if y%30==0 else 11}') for y in range(50,198,10))
plate('measure','#d6e9df',scale+p('M122 64H263V74H122Z',milk)+sprig(303,200,18,1.23),character(133,29,.87))
plate('garden','#d8ecd9',sprig(89,210,-15,1.5)+sprig(306,209,17,1.55)+character(107,-6),p('M99 153H299L266 208H130Z',gold)+''.join(dot(141+i*29,155+8*sin(i),20,[rose,leaf,coral][i%3])+p(f'M{141+i*29} 142q-2 -16 9 -20') for i in range(5))+p('M109 172H289L267 208H130Z',gold)+p('M128 187H275M142 197H259'))
flask=p('M-16 -74H16V-51L42 -4Q44 8 30 8H-30Q-44 8 -42 -4L-16 -51Z',milk)+p('M-24 -34Q0 -23 24 -34L39 -4Q40 5 30 5H-30Q-40 5 -39 -4Z',leaf)+dot(-6,-13,6,milk)+dot(9,-42,4,blue)
plate('lab','#ded8f5',helix(87,167,1.25)+character(100,5,1,'afternoon'),at(290,186,flask)+dot(302,98,7,rose)+dot(279,80,10,milk)+dot(295,59,4,gold))
