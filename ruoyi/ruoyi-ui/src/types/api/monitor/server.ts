interface MemoryUsage {
  total: number
  free: number
  used: number
  usage: number
}

export interface ServerMonitor {
  cpu?: { cpuNum: number; sys: number; used: number; free: number }
  mem?: MemoryUsage
  jvm?: MemoryUsage & {
    name: string
    version: string
    startTime: string
    runTime: string
    home: string
    inputArgs: string
  }
  sys?: { computerName: string; computerIp: string; osName: string; osArch: string; userDir: string }
  sysFiles?: {
    dirName: string
    sysTypeName: string
    typeName: string
    total: string
    free: string
    used: string
    usage: number
  }[]
}
