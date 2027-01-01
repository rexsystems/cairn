"""Rebuild Cairn's dusk landscape and monochrome control atlas using pycairo."""
from pathlib import Path
from math import pi, sin, cos
import random
import cairo

dest = Path(__file__).resolve().parents[1]/'common/src/main/resources/assets/cairn_client/font'
rng = random.Random(72)
r = rng.uniform
surface = cairo.ImageSurface(cairo.FORMAT_ARGB32, 1920, 1080)
c = cairo.Context(surface)
c.scale(2, 2)


def rgb(code):
    return tuple(int(code[i:i+2],16)/255 for i in (0,2,4))


def ink(code, a=1):
    c.set_source_rgba(*rgb(code), a)


def path(points):
    c.move_to(*points[0])
    for point in points[1:]:
        c.line_to(*point)


def poly(points):
    path(points)
    c.close_path()
    c.fill()


def grad(start, end, stops):
    g = cairo.LinearGradient(*start, *end)
    for position, color in stops:
        g.add_color_stop_rgb(position,*rgb(color))
    c.set_source(g)


def dot(x,y,radius):
    c.arc(x,y,radius,0,2*pi)
    c.fill()


def ridge(points, rough):
    out=[]
    for (x,y),(xx,yy) in zip(points,points[1:]):
        n=max(1,int((xx-x)/2))
        for i in range(n):
            t=i/n
            out.append((x+(xx-x)*t, y+(yy-y)*t+rough*r(-1,1)))
    return out+[points[-1]]


def pine(x,y,height):
    c.rectangle(x-height*.009,y-height,.018*height,height)
    c.fill()
    for i in range(18):
        t=i/21
        for sign in (-1,1):
            length=sign*height*(.01+t*r(.12,.22))
            top=y-height+height*t
            poly([(x,top),(x+length,top+abs(length)*.72+height*.055),
                  (x+length*.48,top+abs(length)*.52+height*.05),(x,top+height*.12)])


grad((0,0),(0,356),[(0,'171d41'),(.36,'59486a'),(.65,'db747e'),(.9,'ffb887'),(1,'ffe2a6')])
c.paint()
for _ in range(600):
    ink('fff1da',r(.12,.75))
    dot(r(0,960),r(0,158),r(.15,.72))
glow = cairo.RadialGradient(690,226,30,690,226,252)
glow.add_color_stop_rgba(0,1,.65,.36,.78)
glow.add_color_stop_rgba(1,1,.34,.21,0)
c.set_source(glow)
c.paint()
ink('fff0bd')
dot(690,226,50)
for _ in range(58):
    x,y=r(250,980),r(126,280)
    w=r(16,150)
    ink('ffe1af',r(.03,.16))
    poly([(x-w,y),(x,y-r(1,5)),(x+w*.4,y),(x-w*.25,y+1)])
for x,y,k in [(594,150,4),(603,145,3),(616,151,2),(585,143,2),(768,107,3)]:
    ink('29233a')
    poly([(x-k,y-k*.42),(x,y),(x+k,y-k*.57),(x,y+k*.4)])
for j in range(4):
    pts=[(x,287+j*17+r(-27,21)) for x in range(0,1001,25)]
    ink(['ed967e','cf7778','ac6674','835975'][j])
    poly(ridge(pts,1.5)+[(999,370),(0,370)])
# Layered granite ridges with warm west-facing facets.
for points,base,light in [
    ([(0,212),(330,164),(440,229),(516,169),(542,199),(560,196),(628,268),(714,326),(850,355),(960,360)],'514464','ec927d'),
    ([(0,380),(588,338),(654,295),(725,245),(763,194),(778,206),(827,134),(848,154),(861,149),(894,193),(960,164)],'443c5c','ffac84'),
    ([(0,205),(240,134),(393,233),(455,226),(565,308),(688,353),(960,390)],'342f51','996078')]:
    crest=ridge(points,2)
    grad((0,140),(0,350),[(0,base),(1,'905570')])
    poly(crest+[(960,400),(0,400)])
    for i,(x,y) in enumerate(crest[1:]):
        xx,yy=crest[i]
        if y>=yy: continue
        length=r(6,80)
        ink(light,r(.22,.85))
        poly([(xx,yy),(x,y),(x-length*.4,y+length*.65),(xx-length*.27,yy+length*.31)])
    for x,y in points[1:-1]:
        if y<205:
            ink('ffd2ab',.82)
            poly([(x-13,y+15),(x,y-1),(x+8,y+9),(x+2,y+7),(x-4,y+14),(x-3,y+8)])
grad((0,344),(0,540),[(0,'ea9985'),(.24,'925873'),(1,'202343')])
c.rectangle(0,344,960,196)
c.fill()
for _ in range(1400):
    y=r(344,505)
    x=r(0,960)
    ink('352747',r(.04,.25))
    c.rectangle(x,y,r(2,60),r(.3,1.3));c.fill()
    if y<433:
        ink('ffe69f',r(.06,.68))
        c.rectangle(r(646,712),y,r(1,20),r(.2,1.2));c.fill()
for j,points in enumerate([
    [(0,180),(180,228),(400,298),(523,335),(646,348),(960,349)],
    [(0,376),(525,370),(729,350),(797,318),(852,285),(960,230)],
    [(0,248),(246,247),(423,338),(583,372),(960,409)],
    [(0,508),(510,449),(730,429),(840,372),(960,345)],
    [(0,350),(215,398),(470,490),(687,529),(930,451),(960,416)]]):
    line=ridge(points,1.5)
    ink(['493955','382e4c','21233f','191b33','101426'][j])
    poly(line+[(960,540),(0,540)] if j>=3 else line+[(960,max(y for x,y in line)+2),(0,max(y for x,y in line)+2)])
    for x,y in line:
        if (j%2==0 and x>580) or (j%2 and x<742): continue
        pine(x,y+3,r(.22,1)*[13,23,34,72,115][j])
ink('101426')
for x,y,h in [(948,460,271),(914,461,187),(895,467,146),(40,427,365),(96,421,238)]:
    pine(x,y,h)
# Trail marker on the headland.
ink('101426')
poly([(531,540),(709,457),(753,439),(804,443),(831,462),(960,486),(960,540)])
for x,y,w,h in [(774,444,84,25),(768,421,55,18),(774,405,36,14),(772,393,21,10)]:
    ink('17182c')
    poly([(x-w*.55,y),(x-w*.46,y-h*.65),(x-w*.21,y-h),(x+w*.27,y-h*.92),(x+w*.49,y-h*.45),(x+w*.51,y-1)])
    ink('ed896f')
    poly([(x-w*.55,y),(x-w*.46,y-h*.65),(x-w*.21,y-h),(x+w*.27,y-h*.92),(x-w*.14,y-h*.82),(x-w*.38,y-h*.54)])
veil=cairo.LinearGradient(0,0,590,0)
veil.add_color_stop_rgba(0,.035,.041,.09,.96)
veil.add_color_stop_rgba(.53,.04,.05,.11,.80)
veil.add_color_stop_rgba(1,.04,.05,.11,0)
c.set_source(veil)
c.paint()
surface.write_to_png(str(dest/'summit.png'))

sizes = [12, 14, 16, 19, 22, 24, 28, 32, 36, 38, 42, 44, 48, 57, 64, 66, 72, 76, 88, 96]
surface = cairo.ImageSurface(cairo.FORMAT_ARGB32, 768, 4 * sum(sizes))
top = 0
for size in sizes:
    c=cairo.Context(surface)
    c.translate(0, top)
    c.scale(size / 64, size / 64)
    c.set_line_width(1.8)
    c.set_line_cap(cairo.LINE_CAP_ROUND)
    c.set_line_join(cairo.LINE_JOIN_ROUND)
    ink('ffffff')


    def line(*pts):
        path(pts)
        c.stroke()


    def circle(x,y,rad):
        c.arc(x,y,rad,0,2*pi)
        c.stroke()


    def box(x,y,w,h,rad=1.5):
        for i,(a,b) in enumerate([(x+w-rad,y+rad),(x+w-rad,y+h-rad),(x+rad,y+h-rad),(x+rad,y+rad)]):
            c.arc(a,b,rad,(i-1)*pi/2,i*pi/2)
        c.close_path()
        c.stroke()


    for i in range(32):
        c.save()
        c.translate(i%8*64+2,i//8*64+2)
        c.scale(2.5,2.5)
        if i==0:
            for x in [3,14]:
                for y in [3,14]: box(x,y,7,7)
        if i==1:
            line((8,3),(3,5),(1,10),(5,12),(7,9),(7,21),(17,21),(17,9),(19,12),(23,10),(21,5),(16,3))
            c.arc(12,3,4,0,pi);c.stroke()
        if i==2:
            circle(9,8,4);line((2,20),(3,17),(5,15),(13,15),(15,17),(16,20));line((17,5),(20,7),(20,10),(17,12));line((19,15),(22,18),(22,20))
        if i==3:
            c.arc(12,10,7,pi*.23,pi*.77+2*pi);c.line_to(12,22);c.close_path();c.stroke();circle(12,10,2.5)
        if i==4:
            c.arc(7,14,4,pi*.5,pi*1.52);c.arc(12,10,5.5,pi,2*pi);c.arc(17,14,4,pi*1.5,pi*2.5);c.close_path();c.stroke()
        if i==5:
            for y,x in [(5,8),(12,16),(19,10)]:
                line((3,y),(x-2.5,y));circle(x,y,2.5);line((x+2.5,y),(21,y))
        if i==6: circle(10,10,6.8);line((15,15),(21,21))
        if i==7: line((6,6),(18,18));line((6,18),(18,6))
        if i==8: line((9,5),(16,12),(9,19))
        if i==9: poly([(6,3),(21,12),(6,21)])
        if i==10:
            circle(12,12,9);line((3,12),(21,12));c.save();c.translate(12,12);c.scale(.45,1);circle(0,0,9);c.restore()
        if i==11: c.arc(12,13,8,-pi*.28,pi*1.28);c.stroke();line((12,2),(12,12))
        if i==12: box(3,4,18,13);line((8,21),(16,21));line((12,17),(12,21));line((6,11),(9,11),(11,8),(13,14),(15,11),(18,11))
        if i==13: circle(12,12,7);circle(12,12,2);line((12,2),(12,6));line((12,18),(12,22));line((2,12),(6,12));line((18,12),(22,12))
        if i==14:
            for j in range(4):line((4+5*j,20-4*j),(4+5*j,21))
        if i==15: box(2,5,20,14);line((8,15),(16,15));[dot(x,y,1) for y in [9,12] for x in [6,10,14,18]]
        if i==16: box(5,2,14,20,7);line((12,6),(12,9))
        if i==17: line((12,2),(21,6),(20,14),(17,19),(12,22),(7,19),(4,14),(3,6),(12,2))
        if i==18: line((13,2),(5,14),(11,14),(10,22),(19,9),(13,9),(13,2))
        if i==19: circle(12,12,9);line((12,6),(12,12),(16,14))
        if i==20: line((3,7),(12,2),(21,7),(21,17),(12,22),(3,17),(3,7),(12,12),(21,7));line((12,12),(12,22))
        if i==21: line((2,12),(7,7),(12,5),(17,7),(22,12),(17,17),(12,19),(7,17),(2,12));circle(12,12,3)
        if i==22: line((3,17),(10,10),(14,14),(21,5));line((14,5),(21,5),(21,12))
        if i==23: line((5,12),(10,17),(20,6))
        if i==24: box(3,4,18,16);line((3,10),(21,10));line((10,10),(10,20))
        if i==25:
            for y,w in [(18,18),(11,13),(4,7)]:box(12-w/2,y-2,w,5,2)
        if i==26: line((3,18),(9,7),(12,12),(15,5),(22,18),(3,18))
        if i==27: line((2,9),(7,9),(10,3),(14,21),(17,10),(22,10))
        if i==28: circle(12,12,9);poly([(16,7),(14,14),(8,17),(10,10)])
        if i==29: box(3,3,18,18,5);circle(12,12,4)
        if i==30: line((4,12),(20,12));line((12,4),(12,20))
        if i==31: dot(12,12,9)
        c.restore()
    top += 4 * size
surface.write_to_png(str(dest/'controls.png'))

# One circle per physical radius, packed into rows matching Ui.coverage.
coverage = cairo.ImageSurface(cairo.FORMAT_ARGB32, 2048, 1024)
ctx = cairo.Context(coverage)
ctx.set_source_rgb(1, 1, 1)
x = y = 0
for radius in range(1, 97):
    if x + 2 * radius > 2048:
        x = 0
        y += 2 * (radius - 1)
    assert y + 2 * radius <= 1024
    ctx.arc(x + radius, y + radius, radius, 0, 2 * pi)
    ctx.fill()
    x += 2 * radius
coverage.write_to_png(str(dest / 'coverage.png'))
