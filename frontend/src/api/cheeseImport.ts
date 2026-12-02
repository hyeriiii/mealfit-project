export interface CheeseRow {
  foodCode: string;
  foodName: string;
  manufacturer: string;
  servingSize: string;
  source: string;
  sourceUrl: string;
  energyKcal: number | null;
  carbohydrateG: number | null;
  proteinG: number | null;
  fatG: number | null;
  sodiumMg: number | null;
}

export const cheeseNutrients = [
  ['energyKcal', '열량 (kcal)', ['에너지(kcal)', '열량(kcal)', 'AMT_NUM1']],
  ['carbohydrateG', '탄수화물 (g)', ['탄수화물(g)', 'AMT_NUM6']],
  ['proteinG', '단백질 (g)', ['단백질(g)', 'AMT_NUM3']],
  ['fatG', '지방 (g)', ['지방(g)', 'AMT_NUM4']],
  ['sodiumMg', '나트륨 (mg)', ['나트륨(mg)', 'AMT_NUM13']],
] as const;

export function cheeseNumber(raw: string) {
  const value = raw.trim();
  return /^\d+(?:\.\d+)?$/.test(value) && Number.isFinite(Number(value)) ? Number(value) : null;
}

const normalize = (value: string) => value.replace(/\uFEFF|\s+/g, '').toLowerCase();

export function readCheeseCsv(text: string): CheeseRow[] {
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const char = text[i];
    if (char === '"') {
      if (quoted && text[i + 1] === '"') { field += '"'; i++; }
      else quoted = !quoted;
    } else if (!quoted && (char === ',' || char === '\n' || char === '\r')) {
      row.push(field);
      field = '';
      if (char !== ',') {
        if (char === '\r' && text[i + 1] === '\n') i++;
        rows.push(row);
        row = [];
      }
    } else field += char;
  }
  if (quoted) throw new Error('CSV 따옴표가 닫히지 않았어요.');
  if (field || row.length) rows.push([...row, field]);
  const headers = rows.shift()?.map(normalize) ?? [];
  const column = (...labels: readonly string[]) => labels.map(label => headers.indexOf(normalize(label))).find(i => i >= 0) ?? -1;
  const name = column('식품명', '식품명(국문)', 'FOOD_NM_KR');
  const code = column('식품코드', 'FOOD_CD');
  const basis = column('영양성분함량 기준량', '영양성분 기준량', 'SERVING_SIZE');
  if ([name, code, basis].includes(-1)) throw new Error('식품명·식품코드·영양성분함량 기준량 열이 있는 공식 CSV를 선택해 주세요.');
  const maker = column('제조사명', '업체명', 'MAKER_NM');
  const source = column('출처명', '자료원명');
  const nutrients = cheeseNutrients.map(([, , aliases]) => column(...aliases));
  const result = new Map<string, CheeseRow>();
  for (const cells of rows) {
    const foodName = cells[name]?.trim() ?? '';
    const foodCode = cells[code]?.trim() ?? '';
    const servingSize = cells[basis]?.trim() ?? '';
    const food = normalize(foodName);
    if (!foodCode || !/\d+(?:\.\d+)?\s*g$/i.test(servingSize)
        || !/(모짜렐라|모차렐라|모짜렐러|모차렐러|슈레드.*치즈)/.test(food)
        || /피자|돈[가까][스츠]|핫도그|치밥|볶음|덮밥|김밥|치즈볼|빵|라면|버거|소스|과자|크래커/.test(food)) continue;
    const [energyKcal, carbohydrateG, proteinG, fatG, sodiumMg] = nutrients.map(index => cheeseNumber(cells[index] ?? ''));
    if ([energyKcal, carbohydrateG, proteinG, fatG, sodiumMg].every(value => value === null)) continue;
    const record = { foodName, foodCode, servingSize, manufacturer: cells[maker]?.trim() ?? '',
      source: cells[source]?.trim() ?? '', sourceUrl: '', energyKcal, carbohydrateG, proteinG, fatG, sodiumMg };
    if (!result.has(foodCode)) result.set(foodCode, record);
  }
  return [...result.values()];
}
