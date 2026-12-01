// Interface strings shared by every page. Page prose stays in the page itself;
// an English page will be its own file under src/pages/en/.

import { BASE } from '../site';

export const languages = { ar: 'العربية', en: 'English' } as const;
export type Lang = keyof typeof languages;
export const defaultLang: Lang = 'ar';
export const dirOf = (lang: Lang) => (lang === 'ar' ? 'rtl' : 'ltr');

/** Locales that actually have pages yet. hreflang and the language switch only list these. */
export const publishedLangs: Lang[] = ['ar'];

export const ui = {
  ar: {
    'site.name': 'أوّاب',
    'site.tagline': 'كلما رجعت، وجدته غفورًا',
    'nav.protection': 'الحماية',
    'nav.parents': 'للأهل',
    'nav.setup': 'دليل التفعيل',
    'nav.faq': 'أسئلة',
    'nav.articles': 'مقالات',
    'nav.download': 'تحميل',
    'nav.skip': 'تخطَّ إلى المحتوى',
    'nav.menu': 'القائمة',
    'nav.home': 'الرئيسية',
    'footer.about': 'تطبيق أندرويد مجاني ومفتوح المصدر يحمي من المحتوى الإباحي ويعين على التعافي. بلا حساب، بلا خادم، بلا تتبّع.',
    'footer.pages': 'الصفحات',
    'footer.more': 'المزيد',
    'footer.privacy': 'الخصوصية',
    'footer.contribute': 'ساهم معنا',
    'footer.fortress': 'إعداد الحصن',
    'footer.source': 'المصدر على GitHub',
    'footer.telegram': 'قناة تيليغرام',
    'footer.support': 'مجموعة الدعم',
    'footer.noTracking': 'هذا الموقع لا يستخدم أي أداة إحصاء أو تتبّع، ولا ملفات تعريف ارتباط.',
    'footer.license': 'الشيفرة مرخّصة بـ GPL-3.0',
    'download.cta': 'تحميل أوّاب',
    'download.soon': 'الإصدار الأول قريبًا',
    'meta.android': 'أندرويد ٨ فما فوق',
    'meta.free': 'مجاني ومفتوح المصدر',
    'meta.noAccount': 'بلا حساب',
    'article.updated': 'آخر تحديث',
    'article.readMore': 'اقرأ المقال',
  },
  en: {},
} as const;

export type UiKey = keyof (typeof ui)['ar'];

export function useTranslations(lang: Lang) {
  return (key: UiKey): string => (ui[lang] as Record<string, string>)[key] ?? ui.ar[key];
}

/** "/setup/" for Arabic, "/en/setup/" for English. */
export function localPath(lang: Lang, path: string) {
  const clean = path.startsWith('/') ? path : `/${path}`;
  return BASE + (lang === defaultLang ? clean : `/${lang}${clean}`);
}

/** Arabic-Indic digits, matching the app's ui/text helpers. */
export function arDigits(n: number | string) {
  return String(n).replace(/[0-9]/g, (d) => '٠١٢٣٤٥٦٧٨٩'[Number(d)]);
}
