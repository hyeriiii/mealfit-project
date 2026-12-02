import type { ReactNode } from 'react';
import type { Category, Menu } from '../types/menu';
import { useCounts } from './CommunityCounts';
import { Icon } from './Icon';

const artwork: Record<Category, string> = {
  '라면&간식': '🍜',
  양식: '🍛',
  스낵: '🍚',
  한식: '🍲',
  일식: '🍱',
  중식: '🥢',
};

const priceFormat = new Intl.NumberFormat('ko-KR');
export const won = (value: number) => priceFormat.format(value) + '원';

export function MenuArt({ menu }: { menu: Menu }) {
  const emoji = artwork[menu.category];
  return <span aria-hidden="true" className="menu-art"><span>{emoji}</span></span>;
}

export function FavoriteButton({ menu, saved, onToggle }: {
  menu: Menu; saved: boolean; onToggle: () => void;
}) {
  const count = useCounts()[menu.id]?.hearts;
  return <button type="button" className="heart" aria-label={menu.name + ' 즐겨찾기'}
    aria-pressed={saved} onClick={onToggle}><Icon name="favorites" />{count !== undefined && <small title="찜한 브라우저 수">{count}</small>}</button>;
}

export function MenuCatalog({ items, favorites, onSelect, onToggle, showGroupHeadings = true, preserveOrder = false, renderDetails }: {
  items: readonly Menu[];
  favorites: readonly string[];
  onSelect: (menu: Menu) => void;
  onToggle: (id: string) => void;
  showGroupHeadings?: boolean;
  preserveOrder?: boolean;
  renderDetails?: (menu: Menu) => ReactNode;
}) {
  if (!items.length) return <p className="empty">표시할 메뉴가 없어요.</p>;

  const groups = preserveOrder ? [{ title: "메뉴", items }] : [
    { title: '일반 식사', items: items.filter(menu => !menu.kind) },
    { title: '토핑 및 추가 메뉴', items: items.filter(menu => menu.kind) },
  ];
  return groups.map(group => group.items.length > 0 && (
    <section className="menu-group" key={group.title}>
      {showGroupHeadings && <h2>{group.title}</h2>}
      <ul className="menu-grid">
        {group.items.map(menu => (
          <li className="menu-card" key={menu.id}>
            <button type="button" className={renderDetails ? 'menu-link menu-link-with-details' : 'menu-link'} aria-label={menu.name + ' ' + won(menu.price) + ' 상세 보기'}
              onClick={() => onSelect(menu)}>
              <MenuArt menu={menu} />
              <span className="menu-body">
                <span className="menu-name">{menu.name}</span>
                <strong className="price">{won(menu.price)}</strong>
                <span className="muted">{menu.category}{menu.kind && ' · ' + menu.kind}</span>
              </span>
            </button>
            <FavoriteButton menu={menu} saved={favorites.includes(menu.id)} onToggle={() => onToggle(menu.id)} />
            {renderDetails?.(menu)}
          </li>
        ))}
      </ul>
    </section>
  ));
}
