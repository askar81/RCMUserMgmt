import type { RoleColor } from '../types'

/**
 * Role identity colors. Hues follow a validated categorical order
 * (blue, orange, aqua, yellow, magenta, green) and are always paired
 * with the role name, so identity never relies on color alone.
 */
export const ROLE_STYLES: Record<RoleColor, { dot: string; bar: string; badge: string }> = {
  blue: { dot: 'bg-[#2a78d6]', bar: 'bg-[#2a78d6]', badge: 'bg-blue-50 text-blue-800 ring-blue-200' },
  orange: { dot: 'bg-[#eb6834]', bar: 'bg-[#eb6834]', badge: 'bg-orange-50 text-orange-800 ring-orange-200' },
  aqua: { dot: 'bg-[#1baf7a]', bar: 'bg-[#1baf7a]', badge: 'bg-emerald-50 text-emerald-800 ring-emerald-200' },
  yellow: { dot: 'bg-[#eda100]', bar: 'bg-[#eda100]', badge: 'bg-amber-50 text-amber-800 ring-amber-200' },
  magenta: { dot: 'bg-[#e87ba4]', bar: 'bg-[#e87ba4]', badge: 'bg-pink-50 text-pink-800 ring-pink-200' },
  green: { dot: 'bg-[#008300]', bar: 'bg-[#008300]', badge: 'bg-green-50 text-green-800 ring-green-200' },
}
