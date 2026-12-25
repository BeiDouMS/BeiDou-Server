import request from '@maple/utils/request'

export const login = (username: string, password: string, signal: AbortSignal) =>
  request.post<{ token: string }>('/auth/v1/login', { username, password }, { signal })
export const getInfo = (candidate?: string, signal?: AbortSignal) =>
  request.get<{ name: string, webadmin: number, id: number, menus: string[], permissions: string[] }>('/account/v1/info', { candidate, signal })
export const logout = () => request.delete<void>('/auth/v1/logout')
