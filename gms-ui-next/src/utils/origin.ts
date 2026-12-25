// Spring's CORS filter rejects the request before either account service runs.
export function isOriginRejection(body: unknown) {
  return typeof body === 'string' && body.trim() === 'Invalid CORS request'
}
