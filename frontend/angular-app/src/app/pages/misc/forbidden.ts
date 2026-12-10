import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-forbidden',
  imports: [RouterLink, MatButtonModule, MatIconModule],
  template: `
    <div class="page empty">
      <mat-icon style="font-size:48px;width:48px;height:48px">lock</mat-icon>
      <h1>Accès refusé</h1>
      <p>Votre rôle ne donne pas accès à cette page.</p>
      <a mat-flat-button routerLink="/">Retour à l'accueil</a>
    </div>
  `,
})
export class ForbiddenPage {}
