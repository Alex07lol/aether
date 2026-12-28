"""Verify the local PulseAudio monitor-stream contract using only a private null sink."""
import os, subprocess as sp, tempfile, time, json, math, array
with tempfile.TemporaryDirectory() as d:
 os.environ.update(HOME=d,XDG_RUNTIME_DIR=d,PULSE_SERVER="unix:"+d+"/test")
 daemon=sp.Popen(["pulseaudio","-n","--daemonize=no","--exit-idle-time=-1","--use-pid-file=no","-L","module-native-protocol-unix socket="+d+"/test","-L","module-null-sink sink_name=test rate=48000"],stderr=sp.DEVNULL)
 def info(obj):return json.loads(sp.check_output(["pactl","-f","json","list",obj]))
 children=[]
 try:
  time.sleep(.55)
  for hz in [360,870]:
   fn=d+"/"+str(hz)+".wav"
   sp.run(["ffmpeg","-loglevel","error","-f","lavfi","-i",f"sine=f={hz}:r=48000:d=8",fn],check=True)
   children.append(sp.Popen(["paplay",fn]))
  time.sleep(.3)
  server=json.loads(sp.check_output(["pactl","-f","json","info"]))
  assert server['server_name'].lower()=='pulseaudio',server['server_name']
  sink=info("sinks")[0]
  streams=info("sink-inputs")
  print(sink['index'],sink['monitor_source'],[(s['index'],s['sink'],s['properties']['application.process.id']) for s in streams])
  stream=next(s for s in streams if int(s['properties']['application.process.id'])==children[0].pid)
  proc=sp.Popen(["parec","--raw","--channels=2","--format=s16le","--rate=48000","--latency-msec=30","--monitor-stream="+str(stream['index'])],stdout=sp.PIPE)
  children.append(proc)
  import select
  assert select.select([proc.stdout],[],[],5)[0]
  data=array.array("h",proc.stdout.read(48000*4*2))[::2]
  def level(f):return abs(sum(v*complex(math.cos(i*f*math.pi/24000),math.sin(i*f*math.pi/24000)) for i,v in enumerate(data)))/len(data)
  print(len(data),level(360),level(870))
  assert level(360)>50 and level(870)<level(360)*.01
 finally:
  for c in children:
   c.terminate();c.wait()
  daemon.terminate();daemon.wait()
