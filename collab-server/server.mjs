import http from 'node:http'
import { randomInt, randomBytes, createHash } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { WebSocketServer } from 'ws'
import { Bonjour } from 'bonjour-service'

const token = () => randomBytes(24).toString('hex')
const limit = 40 * 1024 ** 2
export function relay() {
  const rooms = new Map()
  let used = 0, reserved = 0
  const viewer = readFileSync(new URL('./public/viewer.html', import.meta.url))
  const server = http.createServer(async (req,res) => {
    const finish = (code,body) => { res.writeHead(code); res.end(body) }
    res.setHeader('Cache-Control','no-store')
    res.setHeader('X-Content-Type-Options','nosniff')
    res.setHeader('Referrer-Policy','no-referrer')
    if (/^\/join\/\d{6}$/.test(req.url)) {
      res.setHeader('Content-Type','text/html; charset=utf-8')
      return finish(200,viewer)
    }
    if(/^\/(ciphers|hashes)\/[a-z0-9_]+\.js$/.test(req.url)) {
      const [,pkg,file]=req.url.split('/')
      try {
        const js=readFileSync(new URL('./node_modules/@noble/'+pkg+'/esm/'+file,import.meta.url),'utf8')
        res.setHeader('Content-Type','text/javascript')
        return finish(200,js.replace("'@noble/hashes/crypto'","'./crypto.js'"))
      } catch {return finish(404)}
    }
    if(req.url==='/favicon.ico') return finish(204)
    if(req.url==='/health') return finish(200,'MathBoard')
    const match = /^\/rooms\/(\d{6})\/blobs\/([a-f0-9]{64})$/.exec(req.url)
    const room = match && rooms.get(match[1])
    const user = room && [...room.members.values()].find(m=>req.headers.authorization==='Bearer '+m.ticket)
    if(!user) return finish(403)
    const key = match[2], data = room.files.get(key)
    if(req.method==='HEAD'||req.method==='GET') {
      res.setHeader('Content-Type','application/octet-stream')
      if(data) res.setHeader('Content-Length',data.length)
      return finish(data?200:404,data)
    }
    if(req.method!=='PUT'||!room.write(user)) return finish(403)
    const size = Number(req.headers['content-length'])
    if(!(size>0 && size<=limit) || used+reserved+size>512*1024**2) return finish(413)
    reserved+=size
    try {
      const chunks=[]
      for await(const chunk of req) chunks.push(chunk)
      const bytes=Buffer.concat(chunks)
      if(bytes.length!==size||createHash('sha256').update(bytes).digest('hex')!==key) return finish(422)
      if(room.members.get(user.id)!==user||!room.write(user)) return finish(403)
      if(!room.files.has(key)){ room.files.set(key,bytes); used+=size }
      finish(201)
    } catch { finish(400) } finally {reserved-=size}
  })
  const ws=new WebSocketServer({server,maxPayload:2*1024**2,perMessageDeflate:false})
  const send=(m,x)=>{
    if(m.socket.bufferedAmount>12*1024**2) return m.socket.close(1013)
    m.socket.send(JSON.stringify(x))
  }
  function members(r) {
    const list=[...r.members.values()].map(m=>({id:m.id,name:m.name,role:m.host?'HOST':r.edit?'EDITOR':'VIEWER'}))
    for(const m of r.members.values()) send(m,{type:'members',list,edit:r.edit,follow:r.follow,followViewport:r.followViewport})
  }
  ws.on('connection',(socket,req)=>{
    if(req.headers.origin && req.headers.origin!=='http://'+req.headers.host) return socket.close(4003)
    let r,m
    const fail=()=>socket.close(4003,'join denied')
    const timer=setTimeout(()=>{if(!m) fail()},8000)
    socket.on('error',()=>socket.terminate())
    socket.on('pong',()=>socket.alive=true)
    socket.on('close',()=>{
      clearTimeout(timer)
      if(m && r.members.get(m.id)===m) {
        r.members.delete(m.id); r.last=Date.now(); members(r)
      }
    })
    socket.on('message',raw=>{
      try {
        const f=JSON.parse(raw)
        if(!m) {
          if(f.type!=='join'||!/^[-a-z0-9]{8,64}$/i.test(f.id)) return fail()
          let code=f.room
          if(f.create===true) {
            if(rooms.size>=128) return fail()
            do code=String(randomInt(100000,1000000)); while(rooms.has(code))
            rooms.set(code,{secret:token(), members:new Map(), files:new Map(), banned:new Set(),
              edit:false,follow:true,followViewport:true,encrypted:!!f.encrypted,write(u){return u.host||this.edit}})
          }
          r=rooms.get(code)
          if(!r||r.banned.has(f.id)||r.members.size>=40||r.encrypted!==!!f.encrypted) return fail()
          const host=f.create===true||f.secret===r.secret
          if(f.secret&&!host) return fail()
          const old=r.members.get(f.id)
          if(old && old.resume!==f.resume) return fail()
          old?.socket.close(4001)
          m={socket,host,id:f.id,name:String(f.name||'同学').slice(0,20),ticket:token(),resume:token()}
          r.members.set(m.id,m)
          send(m,{type:'joined',room:code,secret:host?r.secret:undefined,resume:m.resume,ticket:m.ticket,host,edit:r.edit,follow:r.follow,followViewport:r.followViewport})
          members(r)
          return
        }
        if(r.members.get(m.id)!==m) return
        if(f.type==='policy'&&m.host) {
          r.edit=!!f.edit; r.follow=!!(f.follow??r.follow); r.followViewport=!!(f.followViewport??r.follow)
          const victim=r.members.get(f.kick)
          if(victim&&!victim.host){r.banned.add(victim.id);r.members.delete(victim.id);victim.socket.close(4004)}
          members(r); return
        }
        const volatile=['presence','live_stroke','viewport_sync'].includes(f.type)
        if(['room_meta','page_sync','preview','viewport_sync'].includes(f.type)?!m.host:
          f.type==='sync_vector'?false:(f.type!=='delta_batch'&&!volatile)||!r.write(m)) return
        if(volatile && raw.length>65536) return
        for(const p of r.members.values()) if(p!==m&&(!f.to||f.to===p.id)&&(!volatile||p.socket.bufferedAmount<131072))
          send(p,{type:f.type,from:m.id,name:m.name,host:m.host,body:f.body})
      } catch { fail() }
    })
  })
  const timer=setInterval(()=>{
    for(const s of ws.clients) { if(s.alive===false) s.terminate(); else {s.alive=false;s.ping()} }
    for(const [id,r] of rooms) if(!r.members.size&&Date.now()-r.last>1800000){
      for(const b of r.files.values()) used-=b.length
      rooms.delete(id)
    }
  },30000)
  timer.unref()
  server.on('close',()=>clearInterval(timer))
  return server
}
if(process.argv[1]===new URL(import.meta.url).pathname || process.argv[1]?.endsWith('server.mjs')) {
  const port=Number(process.env.PORT||8787)
  relay().listen(port,process.env.HOST||'0.0.0.0',()=>{
    console.log('MathBoard relay',port)
    if(!process.env.NO_MDNS) new Bonjour().publish({name:'MathBoard',type:'mathboard',port})
  })
}
