const LOOPBACK_HOSTNAMES = new Set(['localhost', '0.0.0.0', '[::1]', '[::]']);
const LOOPBACK_IPV4_ADDRESS = /^127(?:\.\d{1,3}){3}$/;
const IPV4_ADDRESS = /^(\d{1,3})\.(\d{1,3})\.\d{1,3}\.\d{1,3}$/;
const PRIVATE_IPV6_ADDRESS = /^\[(?:f[cd]|fe[89ab])/;

export function isLoopbackHost(hostname: string): boolean {
  return LOOPBACK_HOSTNAMES.has(hostname) || hostname.endsWith('.localhost') || LOOPBACK_IPV4_ADDRESS.test(hostname);
}

export function isPrivateHost(hostname: string): boolean {
  if (isLoopbackHost(hostname) || PRIVATE_IPV6_ADDRESS.test(hostname) || hostname.endsWith('.local')) return true;
  const address = IPV4_ADDRESS.exec(hostname);
  if (!address) return !hostname.includes('.') && !hostname.startsWith('[');
  const first = Number(address[1]);
  const second = Number(address[2]);
  return first === 10
    || (first === 172 && second >= 16 && second <= 31)
    || (first === 192 && second === 168)
    || (first === 169 && second === 254)
    || (first === 100 && second >= 64 && second <= 127);
}
