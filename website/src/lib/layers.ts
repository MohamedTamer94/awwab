// The four layers of protection, innermost first. Ring geometry is in percent of the ring stage.
// Each label hangs outward from its gold star (left of it on the left side, right of it on the right),
// so the star stays visible and the label never covers the phone.
export const layers = [
  { key: 'browser', name: 'المتصفح', r: 24, angle: 200 },
  { key: 'guard', name: 'الحارس', r: 31, angle: 14 },
  { key: 'dns', name: 'فلتر الشبكة', r: 39, angle: 125 },
  { key: 'fortress', name: 'الحصن', r: 47, angle: 58 },
] as const;
