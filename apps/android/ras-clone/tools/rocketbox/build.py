import subprocess,sys,os,io,json
from pygltflib import GLTF2,Image as GImg,BufferView,Texture
from PIL import Image
RB='/tmp/rb/Assets/Avatars/Professions'
FB='node_modules/fbx2gltf/bin/Linux/FBX2glTF'
def jpeg(path,size,alpha=False):
    im=Image.open(path)
    if alpha:
        im=im.convert('RGBA').resize((size,size),Image.LANCZOS);b=io.BytesIO();im.save(b,'PNG',optimize=True);return b.getvalue(),'image/png'
    im=im.convert('RGB').resize((size,size),Image.LANCZOS);b=io.BytesIO();im.save(b,'JPEG',quality=82,optimize=True);return b.getvalue(),'image/jpeg'
def build(name,out,tex=512):
    d=f'{RB}/{name}';fbx=f'{d}/Export/{name}.fbx'
    subprocess.run([FB,'--binary','--input',fbx,'--output','tmp_'+name],check=True,capture_output=True)
    g=GLTF2().load('tmp_'+name+'.glb')
    pre=[f[:-len('_body_color.tga')] for f in os.listdir(d+'/Textures') if f.endswith('_body_color.tga')][0]
    T=d+'/Textures/'+pre
    files={}
    for m in g.materials:
        part='opacity' if 'opacity' in m.name else ('head' if 'head' in m.name else 'body')
        bc=m.pbrMetallicRoughness.baseColorTexture
        if bc: files[g.textures[bc.index].source]=(T+f'_{part}_color.tga','a' if part=='opacity' else ('h' if part=='head' else 'c'))
        if m.normalTexture: files[g.textures[m.normalTexture.index].source]=(T+f'_{part}_normal.tga','n')
    blob=bytearray(g.binary_blob())
    for ii,im in enumerate(g.images):
        path,kind=files[ii]
        data,mime=jpeg(path,1024 if kind=='h' else (512 if kind in 'na' else tex),alpha=(kind=='a'))
        while len(blob)%4:blob.append(0)
        bv=BufferView(buffer=0,byteOffset=len(blob),byteLength=len(data));blob+=data
        g.bufferViews.append(bv);im.bufferView=len(g.bufferViews)-1;im.mimeType=mime;im.uri=None
    g.buffers[0].byteLength=len(blob);g.set_binary_blob(bytes(blob))
    for m in g.materials:
        m.pbrMetallicRoughness.metallicFactor=0;m.pbrMetallicRoughness.roughnessFactor=.8
        if 'opacity' in m.name: m.alphaMode='MASK';m.alphaCutoff=.5;m.doubleSided=True
    g.animations=[]
    g.save(out);os.remove('tmp_'+name+'.glb')
    print(name,os.path.getsize(out)//1024,'KB')
os.makedirs('out',exist_ok=True)
for n in ['Business_Male_01','Business_Male_02','Business_Male_04','Business_Male_05','Business_Female_01','Business_Female_04']:
    build(n,f'out/{n}.glb')
