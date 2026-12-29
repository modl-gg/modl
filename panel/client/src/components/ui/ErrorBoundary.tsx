import { Component, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { isChunkLoadError, reloadForStaleChunk } from '@/lib/navigation/stale-chunk-recovery';
import { PageLoader } from './PageLoader';

interface ErrorBoundaryProps {
  readonly resetKey: string;
  readonly onFailed?: () => void;
  readonly children: ReactNode;
}

type Failure = 'none' | 'reloading' | 'failed';

interface ErrorBoundaryState {
  readonly failure: Failure;
  readonly resetKey: string;
}

function RenderFailure() {
  const { t } = useTranslation();
  return (
    <LoadFailure
      className="min-h-[200px] justify-center"
      message={t('pages.routeLoadFailed')}
      onRetry={() => { window.location.reload(); }}
    />
  );
}

export class ErrorBoundary extends Component<ErrorBoundaryProps, ErrorBoundaryState> {
  override state: ErrorBoundaryState = { failure: 'none', resetKey: this.props.resetKey };

  static getDerivedStateFromError(error: unknown): Partial<ErrorBoundaryState> {
    return { failure: isChunkLoadError(error) ? 'reloading' : 'failed' };
  }

  static getDerivedStateFromProps(props: ErrorBoundaryProps, state: ErrorBoundaryState): Partial<ErrorBoundaryState> | null {
    if (props.resetKey === state.resetKey) return null;
    return { failure: 'none', resetKey: props.resetKey };
  }

  override componentDidCatch(error: unknown): void {
    if (isChunkLoadError(error) && reloadForStaleChunk()) return;
    if (this.state.failure === 'reloading') this.setState({ failure: 'failed' });
    this.props.onFailed?.();
  }

  override render(): ReactNode {
    const { children, onFailed } = this.props;
    switch (this.state.failure) {
      case 'none':
        return children;
      case 'reloading':
        return onFailed === undefined ? <PageLoader /> : null;
      case 'failed':
        return onFailed === undefined ? <RenderFailure /> : null;
    }
  }
}
