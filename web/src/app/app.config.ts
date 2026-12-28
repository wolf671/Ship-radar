import { ViewportScroller } from '@angular/common';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideRouter, withComponentInputBinding, withInMemoryScrolling } from '@angular/router';
import { MessageService } from '@openng/optimus-ui/api';
import { provideOptimus } from '@openng/optimus-ui/config';
import { routes } from './app.routes';
import { ConfigService } from './core/config/app-config';
import { errorInterceptor } from './core/interceptors/error-interceptor';
import { preset } from './core/theme/preset';
import { ThemeService } from './core/theme/theme-service';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(withInterceptors([errorInterceptor])),
    provideRouter(
      routes,
      withComponentInputBinding(),
      withInMemoryScrolling({ anchorScrolling: 'enabled', scrollPositionRestoration: 'enabled' }),
    ),
    provideOptimus({ theme: { preset, options: { darkModeSelector: '[data-theme="dark"]' } } }),
    MessageService,
    provideAppInitializer(() => {
      inject(ThemeService);
      // A link to a part of a page stops below the floating bar: --bar-space in tokens.scss
      inject(ViewportScroller).setOffset([0, 80]);
      return inject(ConfigService).load();
    }),
  ],
};
