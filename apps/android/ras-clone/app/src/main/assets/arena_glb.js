/* Rigged GLB characters for the debate arena.
 * Debaters  = RobotExpressive (three.js examples, CC0): skinned robot, 14 baked clips, Angry/Surprised/Sad face morphs.
 * Judge     = Ready Player Me avatar (three.js examples): humanoid rig, mouthOpen / mouthSmile morphs for lip-sync.
 * Both get cartoon (toon) shading + ink outline. If anything fails the arena keeps its built-in procedural robots.
 * The character "proxy" values written by animChar() in arena.html (head, arms, mouth, mood) drive these rigs. */
(function(){
"use strict";
var T=window.THREE,L=window.ArenaGLBLibs,M=window.__ARENA_GLB;
var AG=window.ArenaGLB={ready:false,failed:false,_cb:[],inst:[],outlineOn:true,
  onReady:function(f){if(AG.ready)f();else AG._cb.push(f)},
  reset:function(){AG.inst=[]}};
if(!T||!L||!M){AG.failed=true;return}

var ROBOT=null,HUMAN=null;
function buf(s){var b=atob(s),n=b.length,u=new Uint8Array(n);for(var i=0;i<n;i++)u[i]=b.charCodeAt(i);return u.buffer}
function parse(s){
  return new Promise(function(res,rej){
    // WebView on file:// can't fetch() blob: URLs reliably, so decode textures through <img> instead of ImageBitmap
    var cib=window.createImageBitmap;
    try{window.createImageBitmap=undefined;new L.GLTFLoader().parse(buf(s),"",res,rej)}
    catch(e){rej(e)}
    finally{window.createImageBitmap=cib}
  });
}
Promise.all([parse(M.robot),parse(M.human)]).then(function(r){
  ROBOT=r[0];HUMAN=r[1];window.__ARENA_GLB=M=null;
  AG.ready=true;var q=AG._cb;AG._cb=[];q.forEach(function(f){try{f()}catch(e){}});
}).catch(function(e){AG.failed=true;AG.error=String(e)});

/* ---------- shared helpers ---------- */
var grad=null;
function gradient(){
  if(!grad){grad=new T.DataTexture(new Uint8Array([95,95,105,255, 175,175,185,255, 255,255,255,255]),3,1,T.RGBAFormat);
    grad.minFilter=grad.magFilter=T.NearestFilter;grad.generateMipmaps=false;grad.needsUpdate=true}
  return grad;
}
function toon(src,color,emissive){
  var m=new T.MeshToonMaterial({color:color!=null?color:src.color,gradientMap:gradient(),map:src.map||null,normalMap:src.normalMap||null,
    alphaMap:src.alphaMap||null,transparent:src.transparent,opacity:src.opacity,alphaTest:src.alphaTest,side:src.side});
  m.name=src.name;m.emissive=new T.Color(emissive!=null?emissive:0x000000);m.userData.base=m.emissive.clone();
  return m;
}
function outline(mesh,inst){
  var g=mesh.geometry;if(!g.boundingSphere)g.computeBoundingSphere();
  var th=(g.boundingSphere.radius||1)*0.045;
  var mat=new T.MeshBasicMaterial({color:0x05060d,side:T.BackSide});
  mat.onBeforeCompile=function(s){
    s.uniforms.olT={value:th};
    s.vertexShader=s.vertexShader.replace("#include <begin_vertex>","uniform float olT;\nvec3 transformed=position+normalize(normal)*olT;");
  };
  mat.customProgramCacheKey=function(){return "arenaOutline"};
  var o=mesh.isSkinnedMesh?new T.SkinnedMesh(g,mat):new T.Mesh(g,mat);
  if(mesh.isSkinnedMesh)o.bind(mesh.skeleton,mesh.bindMatrix);
  if(mesh.morphTargetInfluences){o.morphTargetInfluences=mesh.morphTargetInfluences;o.morphTargetDictionary=mesh.morphTargetDictionary}
  o.frustumCulled=false;o.visible=AG.outlineOn;
  mesh.add(o);inst.outlines.push(o);
}
var _qh=new T.Quaternion(),_qp=new T.Quaternion(),_qr=new T.Quaternion(),_qd=new T.Quaternion(),_e=new T.Euler();
/* rotate `bone` by a delta given in the character's own frame (x forward-raise, z sideways), on top of its current pose */
function delta(holder,bone,ex,ey,ez,pre){
  holder.getWorldQuaternion(_qh);bone.parent.getWorldQuaternion(_qp);
  _qr.copy(_qh).invert().multiply(_qp);
  _e.set(ex,ey,ez,"XYZ");_qd.setFromEuler(_e);if(pre)_qd.multiply(pre);
  _qp.copy(_qr).invert().multiply(_qd).multiply(_qr).multiply(bone.quaternion);
  bone.quaternion.copy(_qp);
}
function lerp(a,b,k){return a+(b-a)*k}
function flash(mats,f){
  for(var i=0;i<mats.length;i++){var m=mats[i];
    if(f>.01)m.emissive.setRGB(f*.6,f*.08,f*.08);else m.emissive.copy(m.userData.base)}
}

/* ---------- robot debater ---------- */
function makeRobot(col){
  var I={kind:"robot",outlines:[],mats:[],faces:[],acts:{},cur:null,m:{A:0,S:0,U:0},topY:2.4};
  var root=L.SkeletonUtils.clone(ROBOT.scene);
  var holder=new T.Group();holder.add(root);I.holder=holder;
  var meshes=[];root.traverse(function(o){if(o.isMesh&&!o.userData.__ol)meshes.push(o)});
  var tint=new T.Color(col);
  meshes.forEach(function(o){
    var n=o.material.name,m;
    if(n==="Main")m=toon(o.material,tint,tint.clone().multiplyScalar(.2));
    else if(n==="Grey")m=toon(o.material,null,0x15151a);
    else m=toon(o.material,null,0x000000);
    o.material=m;I.mats.push(m);
    if(o.morphTargetDictionary&&o.morphTargetDictionary.Angry!==undefined)I.faces.push(o);
    outline(o,I);
  });
  // animations
  I.mixer=new T.AnimationMixer(root);
  ROBOT.animations.forEach(function(c){I.acts[c.name]=I.mixer.clipAction(c,root)});
  I.acts.Idle.play();I.cur=I.acts.Idle;I.mixer.update(.01);root.updateMatrixWorld(true);
  var B=function(n){return root.getObjectByName(n)};
  I.head=B("Head");
  I.bones={uaX:B("UpperArmR"),uaP:B("UpperArmL"),laX:B("LowerArmR"),laP:B("LowerArmL")}; // X = the −x side arm (proxy "aL")
  // mouth overlay on the head bone (the robot face has no mouth of its own)
  var mouth=new T.Mesh(new T.SphereGeometry(1,16,10),new T.MeshBasicMaterial({color:0x120610}));
  I.head.updateWorldMatrix(true,false);
  var lm=new T.Matrix4().copy(I.head.matrixWorld).invert().multiply(new T.Matrix4().makeTranslation(0,3.3,1.2));
  var ps=new T.Vector3(),pq=new T.Quaternion(),pk=new T.Vector3();lm.decompose(ps,pq,pk);
  mouth.position.copy(ps);mouth.quaternion.copy(pq);I.mouth=mouth;I.mk=pk;I.head.add(mouth);
  // rest pose of the bones we steer by hand
  I.rest=[I.head,I.bones.uaX,I.bones.uaP,I.bones.laX,I.bones.laP].map(function(b){return{b:b,q:b.quaternion.clone()}});
  holder.scale.setScalar(.46);holder.position.y=.1;
  return I;
}
function robotTick(I,c,f){
  var gs=Math.floor(f.t/2.6+c.ph)%4,want="Idle";
  if(f.win)want="Dance";
  else if(f.shocked)want="No";
  else if(f.spk&&f.angry)want="Punch";
  else if(f.spk&&f.happy)want="ThumbsUp";
  else if(f.spk&&gs===0)want="Yes";
  var a=I.acts[want];
  if(a&&I.cur!==a){a.reset();a.time=Math.random()*a.getClip().duration*.5;a.fadeIn(.3).play();if(I.cur)I.cur.fadeOut(.3);I.cur=a}
  var armsOwn=(want==="Dance"||want==="Punch"||want==="ThumbsUp");
  I.rest.forEach(function(r){r.b.quaternion.copy(r.q)});
  I.mixer.update(f.dt);
  var h=I.holder,bn=I.bones;
  if(!armsOwn){
    var ax=c.aL.rotation.x,az=c.aL.rotation.z,px=c.aR.rotation.x,pz=c.aR.rotation.z;
    delta(h,bn.uaX,ax,0,az);delta(h,bn.laX,-Math.max(0,-ax)*.45,0,0);
    delta(h,bn.uaP,px,0,pz);delta(h,bn.laP,-Math.max(0,-px)*.45,0,0);
  }
  delta(h,I.head,c.head.rotation.x,c.head.rotation.y,c.head.rotation.z);
  // face
  var tA=f.angry?.9:0,tS=f.sad?1:0,tU=f.shocked?1:(f.thk?.15:0),k=1-Math.exp(-f.dt*9);
  I.m.A=lerp(I.m.A,tA,k);I.m.S=lerp(I.m.S,tS,k);I.m.U=lerp(I.m.U,tU,k);
  I.faces.forEach(function(o){var d=o.morphTargetDictionary,mi=o.morphTargetInfluences;mi[d.Angry]=I.m.A;mi[d.Sad]=I.m.S;mi[d.Surprised]=I.m.U});
  var w=.5*c.mw,hh=.05+Math.min(.42,.11*c.mo),mk=I.mk;
  I.mouth.scale.set(w*.5*mk.x,hh*.5*mk.y,.07*mk.z);
  flash(I.mats,f.flash);
}

/* ---------- human judge ---------- */
function makeHuman(col){
  var I={kind:"human",outlines:[],mats:[],morphMeshes:[],topY:2.3};
  var root=L.SkeletonUtils.clone(HUMAN.scene);
  var holder=new T.Group();holder.add(root);I.holder=holder;
  var meshes=[];root.traverse(function(o){if(o.isMesh)meshes.push(o)});
  meshes.forEach(function(o){
    if(Array.isArray(o.material))o.material=o.material.map(function(m){return toon(m)});else o.material=toon(o.material);
    [].concat(o.material).forEach(function(m){I.mats.push(m)});
    if(o.morphTargetDictionary&&o.morphTargetDictionary.mouthOpen!==undefined)I.morphMeshes.push(o);
  });
  var B=function(n){return root.getObjectByName(n)};
  I.b={head:B("Head"),neck:B("Neck"),spine:B("Spine2"),aL:B("LeftArm"),aR:B("RightArm"),fL:B("LeftForeArm"),fR:B("RightForeArm")}; // Left = +x side
  I.rest=Object.keys(I.b).map(function(k){return{b:I.b[k],q:I.b[k].quaternion.clone()}});
  // the avatar is in an A-pose: swing the arms down to the sides first (±~30°)
  I.preL=new T.Quaternion().setFromEuler(new T.Euler(0,0,-.53));
  I.preR=new T.Quaternion().setFromEuler(new T.Euler(0,0,.53));
  holder.scale.setScalar(1.1);holder.position.y=.1;
  return I;
}
function humanTick(I,c,f){
  I.rest.forEach(function(r){r.b.quaternion.copy(r.q)});
  var h=I.holder,b=I.b;
  delta(h,b.spine,Math.sin(f.t*1.6+c.ph)*.012+(f.sad?.05:0),0,0);
  // proxy aR is the +x arm (avatar's left), proxy aL the −x arm (avatar's right)
  var lx=c.aR.rotation.x,lz=c.aR.rotation.z,rx=c.aL.rotation.x,rz=c.aL.rotation.z;
  delta(h,b.aL,lx,0,lz,I.preL);delta(h,b.fL,-.12-Math.max(0,-lx)*.5,0,0);
  delta(h,b.aR,rx,0,rz,I.preR);delta(h,b.fR,-.12-Math.max(0,-rx)*.5,0,0);
  delta(h,b.neck,c.head.rotation.x*.4,c.head.rotation.y*.4,c.head.rotation.z*.4);
  delta(h,b.head,c.head.rotation.x*.6,c.head.rotation.y*.6,c.head.rotation.z*.6);
  var open=Math.max(0,Math.min(1,(c.mo-.15)/2.2))*.95;
  var smile=f.happy?.9:f.angry?0:f.spk?.25:.12;
  I.morphMeshes.forEach(function(o){var d=o.morphTargetDictionary,mi=o.morphTargetInfluences;
    mi[d.mouthOpen]=lerp(mi[d.mouthOpen]||0,open,.6);if(d.mouthSmile!==undefined)mi[d.mouthSmile]=lerp(mi[d.mouthSmile]||0,smile,.2)});
  if(I.gavel)I.gavel.rotation.z=.15+(f.bang>0?Math.abs(Math.sin(f.bang*9))*.75:0);
  flash(I.mats,f.flash);
}

/* ---------- public API used by arena.html ---------- */
/* Hides the procedural body parts in `parts` and puts a rigged character on `g`. Returns null if anything goes wrong. */
AG.attach=function(id,g,parts,col){
  if(!AG.ready)return null;
  try{
    var I=id==="judge"?makeHuman(col):makeRobot(col);
    I.inst=I;
    ["body","chest","head","aL","aR"].forEach(function(k){if(parts[k])parts[k].visible=false});
    if(parts.crown){g.add(parts.crown);parts.crown.position.set(0,I.topY,0)}
    g.add(I.holder);AG.inst.push(I);
    I.tick=function(c,f){try{I.kind==="robot"?robotTick(I,c,f):humanTick(I,c,f)}catch(e){AG.tickError=String(e&&e.stack||e)}};
    return I;
  }catch(e){AG.error=String(e);return null}
};
AG.addBench=function(I,bench){
  // sound block + gavel on the judge's bench (hops when the judge bangs)
  var wood=new T.MeshToonMaterial({color:0x6b3f1d,gradientMap:gradient()});
  var blk=new T.Mesh(new T.CylinderGeometry(.13,.15,.06,20),wood);blk.position.set(.55,1.27,.12);bench.add(blk);
  var gav=new T.Group();gav.position.set(.55,1.34,.12);
  var hd=new T.Mesh(new T.CylinderGeometry(.06,.06,.2,16),wood);hd.rotation.z=Math.PI/2;hd.position.set(-.2,.06,0);
  var hl=new T.Mesh(new T.CylinderGeometry(.018,.018,.3,10),wood);hl.rotation.z=Math.PI/2;hl.position.set(-.04,.02,0);
  gav.add(hd);gav.add(hl);bench.add(gav);I.gavel=gav;
};
AG.setOutlines=function(on){
  if(AG.outlineOn===on)return;AG.outlineOn=on;
  AG.inst.forEach(function(I){I.outlines.forEach(function(o){o.visible=on})});
};
var slow=0;
AG.perf=function(dtMs){
  if(!AG.outlineOn)return;
  slow=dtMs>46?slow+1:Math.max(0,slow-1);
  if(slow>60)AG.setOutlines(false); // phone can't keep up: drop the ink outlines
};
})();
