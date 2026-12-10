<#import "layout.ftlh" as layout>
<@layout.email title="Survey Started" button="Go to survey">
    <@layout.headline>
        The survey <b>${surveyName}</b> is now open for submissions.
    </@layout.headline>
    <@layout.detail>
        <p style="margin: 0;">Submission period opened: <b>${startDate}</b></p>
    </@layout.detail>
</@layout.email>
