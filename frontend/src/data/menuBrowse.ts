import type { Menu } from '../types/menu';

export type MenuPriceRange = { min: number; max: number | null };
export type MenuSort = 'default' | 'low' | 'high';

export function browseMenus(items: readonly Menu[], range: MenuPriceRange | null, sort: MenuSort = 'default') {
  const result = items.filter(menu => !range || (menu.price >= range.min && (range.max === null || menu.price <= range.max)));
  if (sort !== 'default') result.sort((a, b) => sort === 'low' ? a.price - b.price : b.price - a.price);
  return result;
}
