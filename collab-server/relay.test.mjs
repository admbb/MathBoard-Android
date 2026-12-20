import test from 'node:test'
import assert from 'node:assert/strict'
import {once} from 'node:events'
import {createHash} from 'node:crypto'
import {WebSocket} from 'ws'
import {relay} from './server.mjs'

test('roles, ordered multicast, isolation, blob integrity, eviction and host resume',{timeout:8000},async t=>{
  const server=relay().listen(0,'127.0.0.1')
  await once(server,'listening')
  const url='http://127.0.0.1:'+server.address().port
  const sockets=[]
  t.after(()=>{for(const s of sockets)s.terminate();server.close()})
  async function join(id,room,secret){
    const s=new WebSocket(url)
    sockets.push(s)
    const messages=[]
    s.on('message',data=>messages.push(JSON.parse(data)))
    await once(s,'open')
    const send=data=>s.send(JSON.stringify(data))
    send({type:'join',id,name:id,create:!room,room,secret})
    const [first]=await once(s,'message')
    return {...JSON.parse(first),messages,send,s}
  }
  const host=await join('teacher1')
  assert.match(host.room,/^\d{6}$/)
  const peer=await join('student1',host.room),other=await join('teacher2')
  assert.equal(peer.host,false)
  const bytes=Buffer.from('test payload')
  const digest=createHash('sha256').update(bytes).digest('hex')
  const call=(who,method,hash=digest)=>fetch(url+'/rooms/'+host.room+'/blobs/'+hash,{
    method,headers:{authorization:'Bearer '+who.ticket},body:method==='PUT'?bytes:null})
  assert.equal((await call(peer,'PUT')).status,403)
  assert.equal((await call(host,'PUT','a'.repeat(64))).status,422)
  assert.equal((await call(host,'PUT')).status,201)
  const head=await call(peer,'HEAD')
  assert.equal(head.status,200)
  assert.equal(Number(head.headers.get('content-length')),bytes.length)
  assert.equal(await (await call(peer,'GET')).text(),bytes.toString())
  assert.equal((await call(other,'GET')).status,403)
  const delta={type:'delta_batch',body:'ink'}
  peer.send(delta)
  peer.send({type:'sync_vector',body:'request'})
  await once(host.s,'message')
  assert.equal(host.messages.at(-1).type,'sync_vector')
  assert(!host.messages.some(m=>m.type==='delta_batch'))
  host.send({type:'policy',edit:true,follow:true})
  await once(peer.s,'message')
  assert.equal(host.followViewport,true)
  assert.equal(peer.messages.at(-1).followViewport,true)
  host.send({type:'policy',edit:true,follow:true,followViewport:false})
  await once(peer.s,'message')
  assert.equal(peer.messages.at(-1).followViewport,false)
  host.send({type:'policy',edit:true,follow:true})
  await once(peer.s,'message')
  assert.equal(peer.messages.at(-1).followViewport,true)
  host.send({type:'viewport_sync',body:'encrypted-position'})
  await once(peer.s,'message')
  assert.equal(peer.messages.at(-1).body,'encrypted-position')
  peer.send({type:'viewport_sync',host:true,body:'spoof'})
  peer.send({...delta,from:'teacher1',host:true})
  await once(host.s,'message')
  assert.equal(host.messages.at(-1).from,'student1')
  assert.equal(host.messages.at(-1).host,false)
  assert(!other.messages.some(m=>m.type==='delta_batch'))
  host.send({type:'policy',kick:'student1'})
  assert.equal((await once(peer.s,'close'))[0],4004)
  assert.equal((await call(peer,'GET')).status,403)
  host.s.close()
  await once(host.s,'close')
  assert.equal((await join('teacher1',host.room,host.secret)).host,true)
})
