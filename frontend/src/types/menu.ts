export const categories = ['라면&간식', '양식', '스낵', '한식', '일식', '중식'] as const;
export type Category = (typeof categories)[number];

export interface Menu {
  id: string;
  name: string;
  category: Category;
  price: number;
  kind?: '토핑' | '추가 메뉴';
}

export interface Budget { min: number; max: number }
