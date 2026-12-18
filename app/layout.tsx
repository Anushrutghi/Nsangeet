import type { Metadata } from "next";
import { Anton, DM_Sans, Mukta, Unbounded } from "next/font/google";
import ServiceWorkerRegister from "./components/ServiceWorkerRegister";
import "./globals.css";

const dmSans = DM_Sans({
  variable: "--font-dm-sans",
  subsets: ["latin"],
});

const unbounded = Unbounded({
  variable: "--font-unbounded",
  subsets: ["latin"],
});

const anton = Anton({
  variable: "--font-anton",
  weight: "400",
  subsets: ["latin"],
});

const mukta = Mukta({
  variable: "--font-mukta",
  weight: "800",
  subsets: ["devanagari"],
});

export const metadata: Metadata = {
  metadataBase: new URL("https://nsangeet.app"),
  title: {
    default: "WUBZ — Nepali, Hindi & English music",
    template: "%s — WUBZ",
  },
  description:
    "WUBZ: a music player and two-deck DJ with 300+ top Nepali, Hindi and English hits, AutoMix crossfades, hot cues and karaoke-synced lyrics. Created by Anushrut Ghimire.",
  applicationName: "WUBZ",
  authors: [{ name: "Anushrut Ghimire", url: "https://www.anushrut.com.np/" }],
  creator: "Anushrut Ghimire",
  publisher: "Anushrut Ghimire",
  category: "music",
  keywords: [
    "Nepali music",
    "Nepali radio",
    "WUBZ",
    "Nsangeet",
    "नेपाली संगीत",
    "रेडियो",
    "Nepali songs",
    "Sabin Rai",
    "John Rai",
    "Bartika Eam Rai",
    "Ankita Pun",
    "Sajjan Raj Vaidya",
    "Sushant KC",
    "Samir Shrestha",
    "Anushrut Ghimire",
  ],
  openGraph: {
    title: "WUBZ — Nepali, Hindi & English music",
    description:
      "Web DJ player — 300+ Nepali, Hindi & English hits with AutoMix and synced lyrics. Created by Anushrut Ghimire.",
    type: "website",
    siteName: "WUBZ",
    url: "https://nsangeet.app",
    images: ["/icons/icon-512.png"],
  },
  twitter: {
    card: "summary_large_image",
    title: "WUBZ — Nepali, Hindi & English music",
    description:
      "Web DJ player — 300+ Nepali, Hindi & English hits with AutoMix and synced lyrics. Created by Anushrut Ghimire.",
    images: ["/icons/icon-512.png"],
  },
  robots: {
    index: true,
    follow: true,
  },
  icons: {
    icon: "/icons/icon-192.png",
    apple: "/apple-touch-icon.png",
  },
  manifest: "/manifest.webmanifest",
  appleWebApp: {
    capable: true,
    statusBarStyle: "black-translucent",
    title: "WUBZ",
  },
  other: {
    "theme-color": "#0b0a0c",
    author: "Anushrut Ghimire",
  },
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    // suppressHydrationWarning: browser extensions inject rtrvr-* / other
    // attributes onto <html> before React hydrates, which triggers a
    // dev-only hydration warning that is not an app bug.
    <html
      lang="ne"
      suppressHydrationWarning
      className={`${dmSans.variable} ${unbounded.variable} ${anton.variable} ${mukta.variable}`}
    >
      <body>
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{
            __html: JSON.stringify({
              "@context": "https://schema.org",
              "@type": "WebSite",
              name: "WUBZ",
              url: "https://nsangeet.app",
              description:
                "Two-deck web DJ player with 300+ top Nepali, Hindi and English hits, AutoMix and karaoke-synced lyrics. Created by Anushrut Ghimire.",
              inLanguage: "ne",
              author: {
                "@type": "Person",
                name: "Anushrut Ghimire",
                url: "https://www.anushrut.com.np/",
                description:
                  "Science student, independent researcher, AI systems and cybersecurity enthusiast from Nepal, and music producer known as Beatable Boxy.",
              },
              publisher: {
                "@type": "Person",
                name: "Anushrut Ghimire",
                url: "https://www.anushrut.com.np/",
              },
            }),
          }}
        />
        {children}
        <ServiceWorkerRegister />
      </body>
    </html>
  );
}
