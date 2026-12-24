// What this device can draw without stuttering.

/**
 * A few phones' worth of memory or two processor cores: live glass blur costs such a device
 * most of its frames. Only Chrome-like browsers say so; elsewhere (iPhones) nothing changes.
 * The same test stands in LOOK_SCRIPT, which runs before this file is loaded.
 */
export const WEAK_TEST = "(function(n){return n.deviceMemory!==undefined&&(n.deviceMemory<=4||n.hardwareConcurrency<=2)})(navigator)";

export function isWeak() {
  if (typeof navigator === "undefined") return false;
  const n = navigator as Navigator & { deviceMemory?: number };
  return n.deviceMemory !== undefined && (n.deviceMemory <= 4 || n.hardwareConcurrency <= 2);
}
