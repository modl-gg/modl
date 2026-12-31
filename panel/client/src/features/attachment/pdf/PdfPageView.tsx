import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { drawPage, type PdfPage } from './pdf-document';
import { canvasScale, type PageBox } from './pdf-layout';

interface PdfPageViewProps {
  readonly page: PdfPage;
  readonly number: number;
  readonly box: PageBox;
  readonly scale: number;
}

export function PdfPageView({ page, number, box, scale }: PdfPageViewProps) {
  const { t } = useTranslation();
  const paperRef = useRef<HTMLDivElement>(null);
  const [failed, setFailed] = useState(page.source === null);
  const { source, width, height, shrink } = page;

  useEffect(() => {
    if (source === null) return undefined;
    let shown = true;
    const cssSize = { width: width * scale, height: height * scale };
    const drawing = drawPage(source, shrink * scale * canvasScale(cssSize, window.devicePixelRatio || 1));
    drawing.canvas.then((canvas) => {
      if (!shown) return;
      canvas.className = 'block h-full w-full';
      paperRef.current?.replaceChildren(canvas);
      setFailed(false);
    }, () => {
      if (shown) setFailed(true);
    });
    return () => {
      shown = false;
      drawing.cancel();
    };
  }, [height, scale, shrink, source, width]);

  return (
    <div
      role="img"
      aria-label={t('attachment.pageNumber', { number })}
      className="absolute left-1/2 -translate-x-1/2 bg-white"
      style={{ top: box.top, width: box.width, height: box.height }}
    >
      <div ref={paperRef} className="h-full w-full" />
      {failed && <p className="absolute inset-0 flex items-center justify-center p-4 text-center text-sm text-black">{t('attachment.pageUnreadable')}</p>}
    </div>
  );
}
