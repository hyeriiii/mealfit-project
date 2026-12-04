import { useEffect, useRef, useState } from 'react';
import logo from '../assets/mealfit-logo.png';
import { communityRequest, type CommunityStats } from '../api/community';
import { CommunityCounts } from '../components/CommunityCounts';
import { goals, type RecommendationCriteria } from '../api/recommendations';
import { Icon } from '../components/Icon';
import { MenuCatalog, won } from '../components/MenuCatalog';
import { MenuDetail } from '../components/MenuDetail';
import { allMenus, menus } from '../data/menus';
import { BudgetPage } from '../pages/BudgetPage';
import { ChatPage } from '../pages/ChatPage';
import { DiaryPage } from '../pages/DiaryPage';
import { MenuBrowse } from '../pages/MenuBrowse';
import { HomePage } from '../pages/HomePage';
import { LoungePage } from '../pages/LoungePage';
import { NutritionReviewPage } from '../pages/NutritionReviewPage';
import { emptyTaste, normalizeTaste, TasteReport, type Taste } from '../pages/TasteReport';
import { RecommendationPage } from '../pages/RecommendationPage';
import { type Budget, type Menu } from '../types/menu';

const tabs = [
  { id: 'home', label: '홈' },
  { id: 'favorites', label: '내 찜' },
  { id: 'diary', label: '식단 리포트' },
  { id: 'chat', label: '채팅' },
  { id: 'budget', label: '내 설정' },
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
  if (hash === '#home/menus') return 'menus';
  if (hash === '#home/recommendations') return 'recommendations';
  if (hash === '#home/recommendations/preferences' || hash === '#taste') return 'taste';
  if (hash === "#budget") return "budget";
  if (import.meta.env.DEV && window.location.hash === '#nutrition-review') return 'nutrition-review';
  if (hash === '#lounge') return 'lounge';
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

  function saveTaste(next: Taste) {
    setPreferences(current => ({ ...current, taste: next }));
  }

  const homeRoute = route === 'home' || route === 'menus' || route === 'recommendations' || route === 'taste';
  const saved = menus.filter(menu => favorites.includes(menu.id));

  return <CommunityCounts.Provider value={counts}><div className={'app-shell' + (route === 'home' ? ' home-shell' : route === 'recommendations' ? ' recommend-shell' : '')}>
    <header className="site-header">
      <a className="brand" href="#home" aria-label="밀핏 홈">
        <img src={logo} alt="" width={1379} height={1141} />
      </a>
      <a className="profile-link" href="#budget" aria-label="내 설정" title="내 설정"><Icon name="profile" /></a>
    </header>
    <main>
      {storageError && <p className="storage-error" role="status">이 브라우저에 찜과 예산을 저장할 수 없어요.</p>}
      {syncError && route !== 'home' && <p className="notice" role="status">내 찜은 이 브라우저에 저장했어요. 공유 집계를 갱신하지 못했어요.{' '}
        <button className="chip" type="button" onClick={() => syncFavorites(currentFavorites.current)}>다시 연결</button></p>}
      {homeRoute && route !== 'home' && <div className="page home-subnav">
        <a className="sub-link" href={route === 'taste' ? '#home/recommendations' : '#home'}>
          {route === 'taste' ? '‹ 밀핏이랑 식사 정하기' : '‹ 홈'}
        </a>
      </div>}
      {route === 'home' && <HomePage budget={budget ? won(budget.min) + " ~ " + won(budget.max) : undefined}
        goal={goals.find(([key]) => key === goal)?.[1]} />}
      {route === 'taste' && <TasteReport favorites={favorites} taste={taste} onSave={saveTaste}
        onSelect={setSelected} onToggle={toggleFavorite} reviewDialogOpen={selected !== null} />}
      {import.meta.env.DEV && route === 'nutrition-review' && <NutritionReviewPage />}
      {(route === 'recommendations' || route === 'taste') && <div hidden={route === 'taste'}>
        <RecommendationPage goal={goal} onGoalChange={value => setPreferences(current => ({ ...current, goal: value }))}
          savedBudget={budget} taste={taste} onTasteChange={saveTaste} onExclude={exclude}
          favorites={saved.map(menu => menu.id)} onSelect={setSelected} onToggle={toggleFavorite} onRecord={recordMeal} />
      </div>}
      {route === 'diary' && <DiaryPage key={diaryMenuId} initialMenuId={diaryMenuId} />}
      {route === 'chat' && <ChatPage />}
      {route === 'lounge' && <LoungePage />}
      {route === 'menus' && <MenuBrowse budget={budget} favorites={saved.map(menu => menu.id)}
        goal={goal} taste={taste} onSelect={setSelected} onToggle={toggleFavorite} />}
      {route === 'favorites' && <section className="page">
        <h1>내 찜</h1>
        {saved.length
          ? <MenuCatalog items={saved} favorites={favorites} onSelect={setSelected} onToggle={toggleFavorite} />
          : <p className="empty">마음에 드는 메뉴의 하트를 누르면 여기에 모여요.</p>}
      </section>}
      {route === 'budget' && <BudgetPage budget={budget} onSave={saveBudget} onClear={() => saveBudget(null)} />}
    </main>
    <nav className="bottom-nav" aria-label="주 메뉴">
      {tabs.map(tab => <a key={tab.id} href={'#' + tab.id} aria-current={(tab.id === 'home' ? homeRoute : route === tab.id) ? 'page' : undefined}>
        <span className="bottom-tab-icon" data-icon={tab.id} aria-hidden="true" /><span>{tab.label}</span>
      </a>)}
    </nav>
    {selected && <MenuDetail key={selected.id} menu={selected} saved={favorites.includes(selected.id)}
      onExclude={taste.excluded.includes(selected.id) ? undefined : () => exclude(selected.id)} onReviewChange={refreshCounts}
      onToggle={() => toggleFavorite(selected.id)} onRecord={() => recordMeal(selected)} onClose={() => setSelected(null)} />}
  </div></CommunityCounts.Provider>;
}
