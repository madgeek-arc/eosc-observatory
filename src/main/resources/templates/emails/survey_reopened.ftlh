<#import "layout.ftlh" as layout>
<@layout.email title="Survey Reopened" button="Go to survey">
    <@layout.headline>
        <b>${surveyName}</b> has been reopened for submissions.
    </@layout.headline>
    <#if deadline??>
    <@layout.detail>
        <p style="margin: 0;">Submission deadline: <b>${deadline}</b></p>
    </@layout.detail>
    </#if>
</@layout.email>
