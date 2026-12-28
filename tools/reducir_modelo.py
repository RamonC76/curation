"""Uso: reducir_modelo.py PP-OCRv6_rec_small.onnx texto.onnx

Reduce el modelo a los caracteres latinos: recorta la última capa, que trae más de 18 mil."""
import onnx,sys
import numpy as np
from onnx import numpy_helper as nh, helper
m=onnx.load(sys.argv[1]); g=m.graph
ch=[p for p in m.metadata_props if p.key=='character'][0].value.split('\n')
N=len(ch)+2
print(N,[ (n.op_type,n.name,list(n.input),list(n.output)) for n in g.node[-6:]])
def sirve(c): return len(c)==1 and (0x21<=ord(c)<=0x7e or 0xa1<=ord(c)<=0x17f or c in '–—‘’“”•…€°')
ix=[i for i,c in enumerate(ch) if sirve(c)]
# salida: 0 = vacío, 1..n = caracteres, último = espacio
col=[0]+[i+1 for i in ix]+[N-1]
con={}
for t in list(g.initializer):
    if N in t.dims:
        a=nh.to_array(t); e=a.shape.index(N); con[t.name]=a.shape
        t.CopyFrom(nh.from_array(np.take(a,col,axis=e).copy(),t.name))
for n in g.node:
    if n.op_type=='Constant':
        for at in n.attribute:
            if at.name=='value' and N in at.t.dims:
                a=nh.to_array(at.t); e=a.shape.index(N); con[n.output[0]]=a.shape
                at.t.CopyFrom(nh.from_array(np.take(a,col,axis=e).copy()))
print(con,len(col))
for o in g.output:
    o.type.tensor_type.shape.dim[-1].dim_value=len(col)
for t in list(g.initializer)+[a.t for n in g.node if n.op_type=='Constant' for a in n.attribute if a.name=='value']:
    if t.dims and np.prod(t.dims)<8 and N in nh.to_array(t).ravel():
        a=nh.to_array(t).copy(); a[a==N]=len(col); print('forma',t.name,a); t.CopyFrom(nh.from_array(a,t.name))
del g.value_info[:]
for p in m.metadata_props:
    if p.key=='character': p.value='\n'.join(ch[i] for i in ix)
onnx.save(m,sys.argv[2]); print(''.join(ch[i] for i in ix))
