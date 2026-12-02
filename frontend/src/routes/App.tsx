import { useEffect, useRef, useState } from 'react';
import { communityRequest, type CommunityStats } from '../api/community';
import { CommunityCounts } from '../components/CommunityCounts';
import { goals, type RecommendationCriteria } from '../api/recommendations';
import { Icon } from '../components/Icon';
import { MenuCatalog, won } from '../components/MenuCatalog';
import { MenuDetail } from '../components/MenuDetail';
import { allMenus, menus } from '../data/menus';
import { BudgetPage } from '../pages/BudgetPage';
import { DiaryPage } from '../pages/DiaryPage';
import { MenuBrowse } from '../pages/MenuBrowse';
import { HomePage } from '../pages/HomePage';
import { NutritionReviewPage } from '../pages/NutritionReviewPage';
import { emptyTaste, normalizeTaste, TasteReport, type Taste } from '../pages/TasteReport';
import { RecommendationPage } from '../pages/RecommendationPage';
import { type Budget, type Menu } from '../types/menu';

const tabs = [
  { id: 'home', label: '홈' },
  { id: 'menus', label: '메뉴' },
  { id: 'favorites', label: '내 찜' },
  { id: 'recommendations', label: '추천' },
  { id: 'diary', label: '식단 기록' },
] as const;
const storageKey = 'campusmeal-frontend-preferences-v1';

interface Preferences { favorites: string[]; budget: Budget | null; taste: Taste; goal?: RecommendationCriteria['goal'] }

function readPreferences(): Preferences {
  try {
    const saved = JSON.parse(localStorage.getItem(storageKey) ?? '{}');
    const favorites = Array.isArray(saved.favorites)
      ? allMenus.filter(menu => saved.favorites.includes(menu.id)).map(menu => menu.id)
      : [];
    const budget = saved.budget;
    return {
      favorites,
      taste: normalizeTaste(saved.taste),
      goal: goals.find(([key]) => key === saved.goal)?.[0],
      budget: budget && Number.isSafeInteger(budget.min) && Number.isSafeInteger(budget.max)
        && budget.min >= 0 && budget.max >= budget.min ? budget : null,
    };
  } catch {
    return { favorites: [], budget: null, taste: emptyTaste };
  }
}

function readRoute() {
  const hash = window.location.hash.split("?")[0];
  if (hash === "#budget") return "budget";
  if (window.location.hash === "#taste") return "taste";
  if (import.meta.env.DEV && window.location.hash === '#nutrition-review') return 'nutrition-review';
  return tabs.find(tab => '#' + tab.id === hash)?.id ?? 'home';
}

export function App() {
  const [route, setRoute] = useState(readRoute);
  const [preferences, setPreferences] = useState(readPreferences);
  const [diaryMenuId, setDiaryMenuId] = useState<string>();
  const [selected, setSelected] = useState<Menu | null>(null);
  const [storageError, setStorageError] = useState(false);
  const { favorites, budget, taste, goal } = preferences;
  const currentFavorites = useRef(favorites);
  const syncQueue = useRef(Promise.resolve());
  const [counts, setCounts] = useState<Record<string, CommunityStats>>({});
  const [syncError, setSyncError] = useState(false);

  function refreshCounts() {
    void communityRequest<Record<string, CommunityStats>>('/stats').then(setCounts).catch(() => setCounts({}));
  }

  function syncFavorites(ids: string[]) {
    const visibleIds = menus.filter(menu => ids.includes(menu.id)).map(menu => menu.id);
    syncQueue.current = syncQueue.current.then(async () => {
      try {
        await communityRequest('/hearts', 'PUT', { menuIds: visibleIds });
        setSyncError(false);
        refreshCounts();
      } catch { setSyncError(true); }
    });
  }

  useEffect(() => {
    syncFavorites(currentFavorites.current);
  }, []);

  function exclude(id: string) {
    setPreferences(current => ({
      ...current, taste: { ...current.taste, excluded: [...new Set([...current.taste.excluded, id])] },
    }));
  }

  useEffect(() => {
    const onHashChange = () => {
      if (window.location.hash !== '#diary') setDiaryMenuId(undefined);
      setSelected(null);
      setRoute(readRoute());
      window.scrollTo(0, 0);
    };
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  useEffect(() => {
    try {
      localStorage.setItem(storageKey, JSON.stringify(preferences));
      setStorageError(false);
    } catch {
      setStorageError(true);
    }
  }, [preferences]);

  function toggleFavorite(id: string) {
    const next = currentFavorites.current.includes(id)
      ? currentFavorites.current.filter(item => item !== id) : [...currentFavorites.current, id];
    currentFavorites.current = next;
    setPreferences(current => ({ ...current, favorites: next }));
    syncFavorites(next);
  }

  function recordMeal(menu: Menu) {
    setDiaryMenuId(menu.id);
    setSelected(null);
    window.location.hash = 'diary';
  }

  function saveBudget(value: Budget | null) {
    setPreferences(current => ({ ...current, budget: value }));
    window.location.hash = 'home';
  }

  const saved = menus.filter(menu => favorites.includes(menu.id));

  return <CommunityCounts.Provider value={counts}><div className={'app-shell' + (route === 'home' ? ' home-shell' : route === 'recommendations' ? ' recommend-shell' : '')}>
    <header className="site-header">
      <a className="brand" href="#home">
        <svg className="brand-spoon" aria-hidden="true" viewBox="0 0 40 32">
          <path fill="#FF005C" d="M1 12C1 2 12-2 20 5 28-2 39 2 39 12v14a4 4 0 0 1-8 0v-10c0-4-6-4-6 0v10a5 5 0 0 1-10 0v-10c0-4-6-4-6 0v10a4 4 0 0 1-8 0Z"/>
          <path fill="#fff" d="M26 14c-2-2-1-5 1-7s5-3 7-1 1 5-1 7-4 3-6 2l-8 9a1 1 0 1 1-2-1Z"/>
        </svg>
        mealfit.
      </a>
      <a className="profile-link" href="#budget" aria-label="내 설정" title="내 설정"><Icon name="profile" /></a>
    </header>
    <main>
      {storageError && <p className="storage-error" role="status">이 브라우저에 찜과 예산을 저장할 수 없어요.</p>}
      {syncError && route !== 'home' && <p className="notice" role="status">내 찜은 이 브라우저에 저장했어요. 공유 집계를 갱신하지 못했어요.{' '}
        <button className="chip" type="button" onClick={() => syncFavorites(currentFavorites.current)}>다시 연결</button></p>}
      {route === 'home' && <HomePage budget={budget ? won(budget.min) + " ~ " + won(budget.max) : undefined}
        goal={goals.find(([key]) => key === goal)?.[1]} />}
      {route === 'taste' && <TasteReport favorites={favorites} taste={taste}
        onSave={next => setPreferences(current => ({ ...current, taste: next }))} />}
      {import.meta.env.DEV && route === 'nutrition-review' && <NutritionReviewPage />}
      {route === 'recommendations' && <RecommendationPage goal={goal} onGoalChange={value => setPreferences(current => ({ ...current, goal: value }))}
        budgetMax={budget?.max} taste={taste} onExclude={exclude} favorites={saved.map(menu => menu.id)} onSelect={setSelected} onToggle={toggleFavorite} onRecord={recordMeal} />}
      {route === 'diary' && <DiaryPage key={diaryMenuId} initialMenuId={diaryMenuId} />}
      {route === 'menus' && <MenuBrowse favorites={favorites} onSelect={setSelected} onToggle={toggleFavorite} />}
      {route === 'favorites' && <section className="page">
        <h1>내 찜</h1>
        {saved.length
          ? <MenuCatalog items={saved} favorites={favorites} onSelect={setSelected} onToggle={toggleFavorite} />
          : <p className="empty">마음에 드는 메뉴의 하트를 누르면 여기에 모여요.</p>}
      </section>}
      {route === 'budget' && <><BudgetPage budget={budget} onSave={saveBudget} onClear={() => saveBudget(null)} />
        <div className="page"><a className="chip" href="#taste">미식 리포트</a></div></>}
    </main>
    <nav className="bottom-nav" aria-label="주 메뉴">
      {tabs.map(tab => <a key={tab.id} href={'#' + tab.id} aria-current={route === tab.id ? 'page' : undefined}>
        <Icon name={tab.id} /><span>{tab.label}</span>
      </a>)}
    </nav>
    {selected && <MenuDetail key={selected.id} menu={selected} saved={favorites.includes(selected.id)}
      onExclude={taste.excluded.includes(selected.id) ? undefined : () => exclude(selected.id)} onReviewChange={refreshCounts}
      onToggle={() => toggleFavorite(selected.id)} onRecord={() => recordMeal(selected)} onClose={() => setSelected(null)} />}
  </div></CommunityCounts.Provider>;
}
