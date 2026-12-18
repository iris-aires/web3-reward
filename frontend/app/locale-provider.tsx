"use client";

import { createContext, useContext, useState, type ReactNode } from "react";
import { localeCookie, messages, type Locale } from "./messages";

const LocaleContext = createContext<{
  locale: Locale;
  changeLocale: (locale: Locale) => void;
} | null>(null);

export function LocaleProvider({ initialLocale, children }: { initialLocale: Locale; children: ReactNode }) {
  const [locale, setLocale] = useState(initialLocale);

  function changeLocale(nextLocale: Locale) {
    setLocale(nextLocale);
    const secure = window.location.protocol === "https:" ? "; Secure" : "";
    document.cookie = `${localeCookie}=${nextLocale}; Path=/; Max-Age=31536000; SameSite=Lax${secure}`;
    document.documentElement.lang = nextLocale;
    document.title = messages[nextLocale].pageTitle;
    document.querySelector('meta[name="description"]')?.setAttribute("content", messages[nextLocale].description);
  }

  return <LocaleContext.Provider value={{ locale, changeLocale }}>{children}</LocaleContext.Provider>;
}

export function useLocale() {
  const context = useContext(LocaleContext);
  if (!context) throw new Error("useLocale must be used inside LocaleProvider");
  return context;
}
