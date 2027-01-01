import sys
b=open(sys.argv[1],'rb').read()
t=b.decode('utf-16') if b[:2] in (b'\xff\xfe',b'\xfe\xff') else b.decode('utf-8','replace')
ls=t.splitlines()
print('\n'.join([l for l in ls if l.startswith('e:') or 'ERROR' in l][:25]))
print([l for l in ls if 'BUILD' in l])
