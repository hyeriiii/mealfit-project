import type { MealNutrition, MealPortion, NutritionCandidate, PortionValues } from '../api/nutrition';
import type { Menu } from '../types/menu';

export const diaryKey = 'campusmeal-diary-v1';
export const customFoodId = 'custom-food';
export const mealsOfDay = ['아침', '점심', '저녁'] as const;
export const intakeUnits = ['g', 'mL', 'serving', 'portion'] as const;
export type IntakeUnit = typeof intakeUnits[number];
export type MealOfDay = typeof mealsOfDay[number];

export interface DiaryEntry {
  id: string;
  date: string;
  meal: MealOfDay;
  menuId: string;
  customName?: string;
  quantity: number;
  unitPrice: number;
  paidAmount?: number;
  intake: { amount: number; unit: IntakeUnit } | null;
}

export const nutrients = [
  { key: 'energyKcal', label: '열량', unit: 'kcal' },
  { key: 'carbohydrateG', label: '탄수화물', unit: 'g' },
  { key: 'proteinG', label: '단백질', unit: 'g' },
  { key: 'fatG', label: '지방', unit: 'g' },
  { key: 'sodiumMg', label: '나트륨', unit: 'mg' },
] as const;

export function localDate(date = new Date()) {
  return [date.getFullYear(), date.getMonth() + 1, date.getDate()]
    .map((value, index) => String(value).padStart(index ? 2 : 4, '0')).join('-');
}

export function isDiaryDate(value: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(value + 'T00:00:00Z');
  return Number.isFinite(date.valueOf()) && date.toISOString().slice(0, 10) === value;
}

function validEntry(value: unknown): value is DiaryEntry {
  if (!value || typeof value !== 'object') return false;
  const item = value as DiaryEntry;
  return typeof item.id === 'string' && item.id.length > 0
    && typeof item.menuId === 'string' && item.menuId.length > 0
    && (item.menuId === customFoodId
      ? typeof item.customName === 'string' && item.customName.trim().length > 0 && item.customName.length <= 100
      : item.customName === undefined)
    && typeof item.date === 'string' && isDiaryDate(item.date) && mealsOfDay.includes(item.meal)
    && Number.isSafeInteger(item.quantity) && item.quantity > 0 && item.quantity <= 999
    && Number.isSafeInteger(item.unitPrice) && item.unitPrice >= 0
    && (item.paidAmount === undefined || Number.isSafeInteger(item.paidAmount) && item.paidAmount >= 0)
    && (item.intake === null || (item.intake && intakeUnits.includes(item.intake.unit)
      && Number.isFinite(item.intake.amount) && item.intake.amount > 0 && item.intake.amount <= 100000));
}

type DiaryStorage = Pick<Storage, 'getItem' | 'setItem'>;

export function readDiary(storage: DiaryStorage): DiaryEntry[] {
  const data: unknown = JSON.parse(storage.getItem(diaryKey) ?? '[]');
  if (!Array.isArray(data)) throw new Error('Invalid diary');
  return data.filter(validEntry);
}

export function recordedMeals(): DiaryEntry[] {
  try {
    return readDiary(localStorage);
  } catch {
    return [];
  }
}

export function writeDiary(storage: DiaryStorage, entries: DiaryEntry[]) {
  storage.setItem(diaryKey, JSON.stringify(entries));
}

export function saveEntry(entries: DiaryEntry[], entry: DiaryEntry) {
  if (!validEntry(entry)) throw new Error('Invalid diary entry');
  return entries.some(item => item.id === entry.id)
    ? entries.map(item => item.id === entry.id ? entry : item)
    : [...entries, entry];
}

export function deleteEntry(entries: DiaryEntry[], id: string) {
  return entries.filter(entry => entry.id !== id);
}

export function forDate(entries: DiaryEntry[], date: string) {
  return entries.filter(entry => entry.date === date);
}

export function foodCostByDate(entries: DiaryEntry[]) {
  const totals = new Map<string, number>();
  for (const entry of entries) {
    totals.set(entry.date, (totals.get(entry.date) ?? 0) + paidAmount(entry));
  }
  return totals;
}

type MeasuredBasis = { amount: number; unit: "g" | "mL" };
type NutritionBasis = MeasuredBasis | { amount: 1; unit: "serving"; equivalent?: MeasuredBasis };

export function nutritionBasis(text: string | null): NutritionBasis | null {
  const value = text?.normalize('NFKC').trim().replaceAll(/\s+/g, '') ?? '';
  const measured = /^(\d+(?:\.\d+)?)(g|ml)$/i.exec(value);
  if (measured) {
    const amount = Number(measured[1]);
    if (Number.isFinite(amount) && amount > 0) {
      return { amount, unit: measured[2].toLowerCase() === 'g' ? 'g' : 'mL' } as const;
    }
  }
  if (/^1(?:인분|회제공량|회분)(?:\((\d+(?:\.\d+)?)(g|ml)\))?$/i.test(value)) {
    const weight = /\((\d+(?:\.\d+)?)(g|ml)\)$/i.exec(value);
    if (weight) {
      const measuredBasis = nutritionBasis(weight[1] + weight[2]);
      if (!measuredBasis || measuredBasis.unit === "serving") return null;
      return { amount: 1, unit: 'serving' as const, equivalent: measuredBasis };
    }
    return { amount: 1, unit: 'serving' as const };
  }
  return null;
}

export function portionAtIntake(portion: MealPortion | null, intake: DiaryEntry['intake'],
  allowComponentGrams = false): PortionValues | null {
  if (!portion?.values || !portion.grams || !intake || !Number.isFinite(intake.amount)
    || intake.amount <= 0 || intake.amount > 100000) return null;
  const factor = intake.unit === 'g' && (!portion.componentOnly || allowComponentGrams) ? intake.amount / portion.grams
    : intake.unit === 'portion' ? intake.amount : null;
  if (factor === null) return null;
  const amount = (value: number | null) => value === null ? null : value * factor;
  return {
    energyKcal: amount(portion.values.energyKcal), carbohydrateG: amount(portion.values.carbohydrateG),
    proteinG: amount(portion.values.proteinG), fatG: amount(portion.values.fatG), sodiumMg: amount(portion.values.sodiumMg),
  };
}

export function analyzeDiary(entries: DiaryEntry[], approved: ReadonlyMap<string, NutritionCandidate | MealNutrition | null>) {
  const rows = entries.map(entry => {
    const record = approved.get(entry.menuId);
    if (record && 'portion' in record && entry.intake?.unit !== 'serving') {
      const calculated = portionAtIntake(record.portion, entry.intake);
      const values = nutrients.map(({ key }) => calculated?.[key] ?? null);
      return { entry, values, counted: values.some(value => value !== null) };
    }
    const candidate = record && 'portion' in record ? record.original : record;
    const basis = candidate?.reviewStatus === 'APPROVED' && !candidate.referenceOnly ? nutritionBasis(candidate.servingSize) : null;
    const comparableBasis = basis?.unit === entry.intake?.unit ? basis
      : basis && 'equivalent' in basis && basis.equivalent?.unit === entry.intake?.unit ? basis.equivalent : null;
    const factor = entry.intake && comparableBasis ? entry.intake.amount / comparableBasis.amount : null;
    const values = nutrients.map(({ key }) => {
      const source = candidate?.[key];
      if (factor === null || typeof source !== 'number' || !Number.isFinite(source) || source < 0) return null;
      const total = source * factor;
      return Number.isFinite(total) ? total : null;
    });
    return { entry, values, counted: values.some(value => value !== null) };
  });
  return {
    rows,
    counted: rows.filter(row => row.counted).length,
    totals: nutrients.map((nutrient, index) => {
      const known = rows.flatMap(row => row.values[index] === null ? [] : [row.values[index]]);
      return { ...nutrient, count: known.length, value: known.length ? known.reduce((a, b) => a + b, 0) : null };
    }),
  };
}

export function entryPrice(menu: Menu, existing?: DiaryEntry) {
  return existing?.menuId === menu.id ? existing.unitPrice : menu.price;
}

export function paidAmount(entry: DiaryEntry) {
  return entry.paidAmount ?? entry.unitPrice * entry.quantity;
}

export function weeklyDiary(entries: DiaryEntry[], today = new Date()) {
  const start = new Date(today.getFullYear(), today.getMonth(), today.getDate(), 12);
  start.setDate(start.getDate() - (start.getDay() + 6) % 7);
  const end = new Date(start);
  end.setDate(end.getDate() + 7);
  const startDate = localDate(start);
  const endDate = localDate(end);
  const records = entries.filter(entry => entry.date >= startDate && entry.date < endDate)
    .sort((a, b) => b.date.localeCompare(a.date) || mealsOfDay.indexOf(a.meal) - mealsOfDay.indexOf(b.meal));
  return {
    records, total: records.reduce((sum, entry) => sum + paidAmount(entry), 0),
    meals: new Set(records.map(entry => entry.date + ':' + entry.meal)).size,
  };
}
