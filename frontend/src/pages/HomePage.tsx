import cloud from '../assets/mealfit-cloud.png';
import { Icon } from '../components/Icon';
import { LoungePreview } from './LoungePage';

export function HomePage({ budget, goal }: { budget?: string; goal?: string }) {
  return <section className="home-page">
    <div className="home-card hero">
      <p className="hero-location"><Icon name="location" />충남대학교 제1학생회관</p>
      <div className="hero-content">
        <div className="hero-copy">
          <h1>오늘은 뭐 먹을까요?</h1>
          <p>내 예산과 식단 목표에 맞는<br className="hero-break" /> 학식을 찾아봐요.</p>
        </div>
        <img src={cloud} alt="숟가락으로 밥을 먹는 분홍 구름" width={1535} height={1025} fetchPriority="high" />
      </div>
      <a className="hero-cta" href="#home/recommendations">맞춤 메뉴 추천받기 <Icon name="arrow" /></a>
    </div>
    <a className="home-card home-menu" href="#home/menus">
      <span className="home-menu-icon"><Icon name="menus" /></span>
      <span><strong>학식 메뉴</strong><small>메뉴와 가격</small></span>
      <Icon name="arrow" />
    </a>
    <section className="home-conditions" aria-labelledby="home-conditions-title">
      <div className="home-conditions-head">
        <h2 id="home-conditions-title">내 추천 조건</h2>
        <a href="#budget">설정 <Icon name="arrow" /></a>
      </div>
      <div className="home-card home-conditions-card">
        <a href="#budget"><Icon name="budget" /><span>예산</span><span>{budget ?? '설정하기'}</span><Icon name="arrow" /></a>
        <a href="#home/recommendations?edit=goal"><Icon name="goal" /><span>식단 목표</span><span>{goal ?? '설정하기'}</span><Icon name="arrow" /></a>
      </div>
    </section>
    <LoungePreview />
  </section>;
}
