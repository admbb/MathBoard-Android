import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'
import { webcrypto } from 'node:crypto'

test('portrait follow, manual override, recovery and annotation coordinates', () => {
  const html = readFileSync(new URL('./public/viewer.html',import.meta.url),'utf8')
  const script = html.split('<script type="module">')[1].split('</script>')[0].replace(/^import .*$/gm,'')
  const frames=[],sent=[],nodes={}
  let socket
  const ctx = new Proxy({}, {get:(o,k)=>o[k]??(()=>{})})
  function element(id){
    const flags=new Set()
    return nodes[id]??={
      classList:{
        toggle(k,on=!flags.has(k)){if(on)flags.add(k);else flags.delete(k)},
        contains:k=>flags.has(k),remove:k=>flags.delete(k)
      },
      getContext:()=>ctx,setPointerCapture(){},
      getBoundingClientRect:()=>({left:0,top:54,width:1080,height:1920}),
      addEventListener(k,cb){this[k]=cb}
    }
  }
  const env=vm.createContext({
    location:{pathname:'/join/123456',host:'localhost',hash:''},
    crypto:webcrypto,bytesToHex:b=>Buffer.from(b).toString('hex'),
    TextEncoder,TextDecoder,URLSearchParams,performance,
    WebSocket:class {constructor(){socket=this;this.readyState=1}send(data){sent.push(JSON.parse(data))}},
    document:{getElementById:element},window:{devicePixelRatio:3,addEventListener(){}},
    requestAnimationFrame:cb=>frames.push(cb),setInterval(){}
  })
  vm.runInContext(script,env)
  function emit(f){
    socket.onmessage({data:JSON.stringify(f)})
    for(let i=0;frames.length;i++){assert.ok(i<200);frames.shift()()}
  }
  const vp=(cx,host=true,page='p')=>emit({type:'viewport_sync',host,body:JSON.stringify({page,cx,cy:877,vw:1440,vh:900})})
  const view=()=>vm.runInContext('({...view})',env)
  const board=nodes.board
  assert.equal(board.width,2160)
  emit({type:'members',list:[],edit:true,follow:false,followViewport:true})
  emit({type:'page_sync',body:'p'})
  vp(620)
  assert.equal(view().scale,.75)
  assert.equal(view().tx,75)
  vp(1,false);vp(9,true,'other');vp(null)
  assert.equal(view().tx,75)
  vp(620)
  const p={button:0,pointerId:1,clientX:540,clientY:1014}
  board.wheel({...p,deltaY:-100,preventDefault(){}})
  assert.ok(view().scale>.75)
  const manual=view()
  vp(500)
  assert.deepEqual(view(),manual)
  assert.equal(nodes.follow.textContent,'回到讲师视角')
  nodes.follow.onclick()
  vp(500)
  assert.equal(view().tx,165)
  nodes.pen.onclick()
  board.onpointerdown(p)
  board.onpointerup(p)
  const stroke=JSON.parse(sent.at(-1).body)[0].value
  assert.equal(stroke.points[0].x,500)
  assert.equal(stroke.points[0].y,877)
  nodes.pen.onclick()
  board.onpointerdown(p)
  board.onpointerdown({...p,pointerId:2,clientX:640})
  board.onpointermove({...p,pointerId:2,clientX:740})
  assert.equal(view().scale,1.5)
  emit({type:'members',list:[],follow:false})
  assert.equal(nodes.follow.hidden,true)
})
