const paths = {
  location: 'M20 10c0 5-8 11-8 11S4 15 4 10a8 8 0 1 1 16 0Zm-5 0a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z',
  goal: 'M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Zm-10 6v-7m0 3c0-5 2-6 5-7 0 4-1 6-5 7m0 1c-2-1-3-2-4-3',
  home: 'M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z',
  menus: 'M3 16a9 9 0 0 1 18 0H3Zm-1 3h20m-8-14a2 2 0 1 0-4 0',
  favorites: 'M20.8 8.6c0 4-8.8 9.4-8.8 9.4S3.2 12.6 3.2 8.6A4.5 4.5 0 0 1 12 7a4.5 4.5 0 0 1 8.8 1.6Z',
  budget: 'M4 7h15a2 2 0 0 1 2 2v10H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2h13m3 6h-5a2 2 0 0 0 0 4h5',
  recommendations: 'M12 2c1.5 7 3 8.5 10 10-7 1.5-8.5 3-10 10-1.5-7-3-8.5-10-10 7-1.5 8.5-3 10-10Z',
  diary: 'M7 3h11a3 3 0 0 1 3 3v12a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3ZM2 7h4m-4 5h4m-4 5h4m4-5 2 2 5-5',
  profile: 'M16 8a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM4.5 20a7.5 7.5 0 0 1 15 0',
  chat: 'M21 11a8 8 0 0 1-8 8H6l-4 3v-7a8 8 0 0 1 8-12h3a8 8 0 0 1 8 8ZM7 9h9m-9 4h6',
  arrow: 'M4 12h15m-5-5 5 5-5 5',
} as const;

export function Icon({ name }: { name: keyof typeof paths }) {
  return <svg aria-hidden="true" viewBox="0 0 24 24" width="24" height="24" fill="none"
    stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
    <path d={paths[name]} />
  </svg>;
}
