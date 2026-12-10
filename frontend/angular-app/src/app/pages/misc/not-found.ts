import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-not-found',
  imports: [RouterLink, MatButtonModule, MatIconModule],
  template: `
    <div class="page empty">
      <mat-icon style="font-size:48px;width:48px;height:48px">search_off</mat-icon>
      <h1>Page introuvable</h1>
      <a mat-flat-button routerLink="/">Retour à l'accueil</a>
    </div>
  `,
})
export class NotFoundPage {}
