import { useState, type ImgHTMLAttributes, type ReactNode } from "react";
import { cachedPicture } from "../core/pictures";

type Props = Omit<ImgHTMLAttributes<HTMLImageElement>, "src" | "alt"> & {
  src: string | null | undefined;
  alt?: string;
  /** Largest side in real pixels, for icons. Leave it out to show the original. */
  size?: number;
  /** Shown without a picture, and when it can't be loaded. */
  fallback?: ReactNode;
};

/** A picture from the web, kept on disk by the launcher. */
export function WebPicture({ src, alt = "", size, fallback = null, ...rest }: Props) {
  const [failed, setFailed] = useState<string | null>(null);
  if (!src || failed === src) return <>{fallback}</>;
  return <img decoding="async" {...rest} src={cachedPicture(src, size)} alt={alt} onError={() => setFailed(src)} />;
}
